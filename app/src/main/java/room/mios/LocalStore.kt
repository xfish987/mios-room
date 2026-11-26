package room.mios

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Entity(tableName = "local_documents") data class LocalDocument(@PrimaryKey val id: Int = 1, val payload: String)
@Dao interface LocalDao {
    @Query("SELECT id FROM local_documents WHERE id = 1") fun observe(): Flow<Int?>
    @Query("SELECT length(payload) FROM local_documents WHERE id = 1") suspend fun payloadLength(): Int?
    @Query("SELECT substr(payload, :start, :count) FROM local_documents WHERE id = 1") suspend fun payloadChunk(start: Int, count: Int): String
    // Keep each cursor row below CursorWindow limits, including existing oversized documents.
    @Transaction suspend fun read(): LocalDocument? {
        val length = payloadLength() ?: return null
        val payload = buildString { var start = 1; while (start <= length) { append(payloadChunk(start, 131072)); start += 131072 } }
        return LocalDocument(payload = payload)
    }
    @Upsert suspend fun save(document: LocalDocument)
}
@Database(entities = [LocalDocument::class], version = 1, exportSchema = true)
abstract class MioDatabase : RoomDatabase() { abstract fun local(): LocalDao }
val Context.preferences by preferencesDataStore("mio_preferences")

class LocalStore(private val context: Context) {
    private val db = Room.databaseBuilder(context, MioDatabase::class.java, "mio.db").build()
    private val dao = db.local()
    private val preferences = context.preferences
    private val lock = Mutex()
    val data = dao.observe().map { dao.read()?.let { codec.decodeFromString<AppData>(it.payload) } ?: AppData() }
    val settings = preferences.data.map { it[stringPreferencesKey("settings")]?.let { raw -> codec.decodeFromString<Settings>(raw) } ?: Settings() }
    suspend fun initialize() = lock.withLock {
        if (dao.read() == null) dao.save(LocalDocument(payload = codec.encodeToString(sampleData())))
        else updateUnlocked { data -> data.copy(stories = data.stories.map { story -> story.copy(messages = story.messages.map { if (it.status == "running") it.copy(status = "partial") else it }) }) }
        val bundled = context.bundledRongPreset()
        updateUnlocked { it.withCurrentBundledPreset(bundled, context.bundledMeowssiahPreset()) }
        val mioAvatar = context.assets.open("avatar-presets/cover-01.jpg").use { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) }
        updateUnlocked { it.withBundledMioAvatar(mioAvatar).withBundledMioCard() }
        updateUnlocked { current -> if (current.bundledCardsVersion >= BUNDLED_CARDS_VERSION) current else current.withBundledCards(context.bundledCards()) }
        updateUnlocked(LongMemory::recover)
        val config = settings.first()
        if (config.channels.isEmpty()) {
            val channel = AiChannel(id = if (config.baseUrl.contains("api.deepseek.com")) "deepseek" else "legacy", name = if (config.baseUrl.contains("api.deepseek.com")) "DeepSeek" else "原有自定义渠道", provider = if (config.baseUrl.contains("api.deepseek.com")) "deepseek" else "custom", baseUrl = config.baseUrl, model = config.model, temperature = config.temperature, topP = config.topP, maxTokens = config.maxTokens, contextChars = config.contextChars)
            val oldKey = secret("chat")
            if (oldKey.isNotBlank()) setSecret("channel_${channel.id}", oldKey)
            saveSettings(config.copy(channels = listOf(channel), activeChannelId = channel.id))
            setSecret("chat", "")
        }
    }
    private suspend fun updateUnlocked(block: (AppData) -> AppData) {
        val current = dao.read()?.let { codec.decodeFromString<AppData>(it.payload) } ?: AppData()
        dao.save(LocalDocument(payload = codec.encodeToString(block(current))))
    }
    suspend fun update(block: (AppData) -> AppData) = lock.withLock { updateUnlocked(block) }
    suspend fun exportBackup(output: java.io.OutputStream) = lock.withLock {
        val snapshot = dao.read()?.let { codec.decodeFromString<AppData>(it.payload) } ?: error("数据尚未准备好")
        BackupArchive.write(output, snapshot, settings.first()) { name -> java.io.File(context.filesDir, "reading-fonts/$name") }
    }
    suspend fun restoreBackup(incoming: StagedBackup) = lock.withLock {
        val oldDocument = dao.read()
        val oldSettings = settings.first()
        val written = mutableListOf<java.io.File>()
        try {
            val remap = incoming.fonts.mapValues { (_, source) ->
                val name = "${newId()}.font"
                val file = java.io.File(context.filesDir, "reading-fonts/$name").apply { parentFile?.mkdirs() }
                written += file; source.copyTo(file)
                android.graphics.Typeface.createFromFile(file)
                name
            }
            val config = incoming.settings?.let { it.copy(readingFonts = it.readingFonts.map { font -> font.copy(fileName = remap.getValue(font.fileName)) }) }
            val migrated = incoming.data.withCurrentBundledPreset(context.bundledRongPreset(), context.bundledMeowssiahPreset())
                .withBundledMioAvatar(context.assets.open("avatar-presets/cover-01.jpg").use { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) })
                .let { data -> if (data.bundledCardsVersion >= BUNDLED_CARDS_VERSION) data else data.withBundledCards(context.bundledCards()) }
            dao.save(LocalDocument(payload = codec.encodeToString(LongMemory.recover(migrated))))
            config?.let { saveSettings(it) }
        } catch (error: Exception) {
            oldDocument?.let { dao.save(it) }; saveSettings(oldSettings)
            written.forEach { it.delete() }
            throw error
        }
    }
    suspend fun saveSettings(settings: Settings) { preferences.edit { it[stringPreferencesKey("settings")] = codec.encodeToString(settings) } }
    suspend fun updateSettings(change: (Settings) -> Settings) {
        preferences.edit { values ->
            val key = stringPreferencesKey("settings")
            val current = values[key]?.let { codec.decodeFromString<Settings>(it) } ?: Settings()
            values[key] = codec.encodeToString(change(current))
        }
    }
    suspend fun secret(name: String): String {
        val raw = preferences.data.first()[stringPreferencesKey("secret_$name")] ?: return ""
        val parts = raw.split(':')
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
        return String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
    }
    suspend fun setSecret(name: String, value: String) {
        if (value.isEmpty()) { preferences.edit { it.remove(stringPreferencesKey("secret_$name")) }; return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        preferences.edit { it[stringPreferencesKey("secret_$name")] = encrypted }
    }
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("mios_room_api", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("mios_room_api", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
}


