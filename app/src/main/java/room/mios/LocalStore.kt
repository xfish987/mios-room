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
    @Query("SELECT * FROM local_documents WHERE id = 1") fun observe(): Flow<LocalDocument?>
    @Query("SELECT * FROM local_documents WHERE id = 1") suspend fun read(): LocalDocument?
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
    val data = dao.observe().map { it?.let { codec.decodeFromString<AppData>(it.payload) } ?: AppData() }
    val settings = preferences.data.map { it[stringPreferencesKey("settings")]?.let { raw -> codec.decodeFromString<Settings>(raw) } ?: Settings() }
    suspend fun initialize() = lock.withLock {
        if (dao.read() == null) dao.save(LocalDocument(payload = codec.encodeToString(sampleData())))
        else updateUnlocked { data -> data.copy(stories = data.stories.map { story -> story.copy(messages = story.messages.map { if (it.status == "running") it.copy(status = "partial") else it }) }) }
        updateUnlocked { data ->
            if (data.bundledPresetVersion >= 1) data else {
                val preset = TavernPresets.read(context.assets.open("presets/rong-rhea-v8.json").bufferedReader().use { it.readText() }, "RONG × Rhea｜緋墨書房 V8-1").copy(id = "rong-rhea-v8")
                data.copy(presets = data.presets + preset, bundledPresetVersion = 1)
            }
        }
        updateUnlocked { data -> data.copy(presets = data.presets.map { preset ->
            if (preset.id != "gentle") preset else {
                val required = defaultPreset().entries.filter { it.id in listOf("charPersonality", "worldInfoBefore", "worldInfoAfter", "jailbreak") && preset.entries.none { existing -> existing.id == it.id } }
                preset.copy(entries = preset.entries.filterNot { it.id == "userLastReply" }.toMutableList().apply { val at = indexOfFirst { it.id == "charDescription" }.takeIf { it >= 0 } ?: 0; addAll(at, required.filter { it.id != "jailbreak" }); addAll(required.filter { it.id == "jailbreak" }) }, source = if (preset.source.isEmpty()) defaultPreset().source else preset.source)
            }
        }) }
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
    suspend fun saveSettings(settings: Settings) { preferences.edit { it[stringPreferencesKey("settings")] = codec.encodeToString(settings) } }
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
