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
    @Query("SELECT length(CAST(payload AS BLOB)) FROM local_documents WHERE id = :id") suspend fun payloadLength(id: Int = 1): Int?
    @Query("SELECT substr(CAST(payload AS BLOB), :start, :count) FROM local_documents WHERE id = :id") suspend fun payloadChunk(start: Int, count: Int, id: Int): ByteArray
    // Keep each cursor row below CursorWindow limits, including existing oversized documents.
    @Transaction suspend fun read(id: Int = 1): LocalDocument? {
        val length = payloadLength(id) ?: return null
        val bytes = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val chunk = payloadChunk(offset + 1, minOf(1024 * 1024, length - offset), id)
            check(chunk.isNotEmpty())
            chunk.copyInto(bytes, offset)
            offset += chunk.size
        }
        return LocalDocument(id, bytes.decodeToString())
    }
    @Query("DELETE FROM local_documents WHERE id = :id") suspend fun remove(id: Int)
    @Upsert suspend fun save(document: LocalDocument)
}
@Database(entities = [LocalDocument::class], version = 1, exportSchema = true)
abstract class MioDatabase : RoomDatabase() { abstract fun local(): LocalDao }
val Context.preferences by preferencesDataStore("mio_preferences")

class LocalStore(private val context: Context, databaseName: String = "mio.db") : java.io.Closeable {
    private val db = Room.databaseBuilder(context, MioDatabase::class.java, databaseName).build()
    override fun close() = db.close()
    private val dao = db.local()
    private val preferences = context.preferences
    private val lock = Mutex()
    private var cached: AppData? = null
    private var records: Map<String, Int> = emptyMap()
    private var indexed = false
    private data class CachedCard(val card: Character, val bytes: Int)
    private val recentCards = object : android.util.LruCache<String, CachedCard>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: CachedCard) = value.bytes
    }
    private suspend fun detail(id: String): Character {
        recentCards.get(id)?.let { return it.card }
        val json = checkNotNull(dao.read(records.getValue(id))).payload
        val card = codec.decodeFromString<Character>(json)
        check(card.id == id)
        recentCards.put(id, CachedCard(card, (json.length.toLong() * 3 + 512).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
        return card
    }
    suspend fun loadCharacter(id: String): Character = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        lock.withLock { val card = current().characters.first { it.id == id }; if (card.directoryOnly) detail(id) else card }
    }
    private suspend fun complete(data: AppData) = data.copy(characters = data.characters.map { if (it.directoryOnly) detail(it.id) else it })

    private suspend fun current(): AppData {
        cached?.let { return it }
        val stored = dao.read()?.let { codec.decodeFromString<AppData>(it.payload) } ?: AppData()
        fun migrateBindings(bindings: Map<String, String>): Map<String, String> = buildMap {
            for (story in stored.stories) {
                val bound = bindings[story.id] ?: bindings[story.characterId]
                if (bound != null) put(story.id, bound)
            }
        }
        val core = stored.copy(personaBindings = migrateBindings(stored.personaBindings),
            presetBindings = migrateBindings(stored.presetBindings))
        val index = dao.read(3)
        indexed = index != null
        records = index?.let { codec.decodeFromString<Map<String, Int>>(it.payload) }.orEmpty()
        val cards = if (indexed) codec.decodeFromString<List<Character>>(checkNotNull(dao.read(2)).payload).map { it.copy(directoryOnly = true) }
            else dao.read(2)?.let { codec.decodeFromString<List<Character>>(it.payload) } ?: core.characters
        return core.copy(characters = cards).also { cached = it }
    }

    private suspend fun persist(next: AppData) {
        if (indexed && next.characters === cached?.characters) {
            dao.save(LocalDocument(payload = codec.encodeToString(next.copy(characters = emptyList()))))
            cached = next
            return
        }
        val old = cached?.characters.orEmpty().associateBy { it.id }
        val previousRecords = records
        val nextRecords = records.toMutableMap()
        val changed = mutableSetOf<String>()
        var nextId = (records.values.maxOrNull() ?: 3) + 1
        val summaries = db.withTransaction {
            val cards = next.characters.map { item ->
                val previous = old[item.id]
                if (indexed && item.directoryOnly && item === previous) return@map item
                val card = if (item.directoryOnly) detail(item.id).copy(tags = item.tags,
                    hiddenRecentChatAt = item.hiddenRecentChatAt, hiddenRecentBookAt = item.hiddenRecentBookAt)
                    else item
                val key = nextRecords.getOrPut(item.id) { nextId++ }
                dao.save(LocalDocument(key, codec.encodeToString(card)))
                changed.add(item.id)
                if (item.directoryOnly) item else card.directoryEntry()
            }
            val ids = cards.mapTo(mutableSetOf()) { it.id }
            for ((id, key) in previousRecords) if (id !in ids) {
                dao.remove(key)
                nextRecords.remove(id)
                changed.add(id)
            }
            if (!indexed || nextRecords != records) dao.save(LocalDocument(3, codec.encodeToString(nextRecords)))
            dao.save(LocalDocument(2, codec.encodeToString(cards)))
            dao.save(LocalDocument(payload = codec.encodeToString(next.copy(characters = emptyList()))))
            cards
        }
        changed.forEach(recentCards::remove)
        records = nextRecords
        indexed = true
        cached = next.copy(characters = summaries)
    }
    val directory = dao.observe().map { lock.withLock { current() } }.flowOn(kotlinx.coroutines.Dispatchers.IO)
    val data = dao.observe().map { lock.withLock { complete(current()) } }.flowOn(kotlinx.coroutines.Dispatchers.IO)
    val settings = preferences.data.map { it[stringPreferencesKey("settings")]?.let { raw -> codec.decodeFromString<Settings>(raw) } ?: Settings() }
    suspend fun initialize() = lock.withLock {
        val existing = current()
        val fresh = !indexed && dao.payloadLength() == null
        var data = if (fresh) sampleData() else existing
        if (data.stories.any { story -> story.messages.any { it.status == "running" } }) {
            data = data.copy(stories = data.stories.map { story ->
                story.copy(messages = story.messages.map { if (it.status == "running") it.copy(status = "partial") else it })
            })
        }
        if (data.bundledPresetVersion < CURRENT_BUNDLED_PRESET_VERSION) {
            data = data.withCurrentBundledPreset(context.bundledRongPreset(), context.bundledMeowssiahPreset())
        }
        data = data.withMoonCheese(context)
        if (data.bundledChocochipVersion < CHOCOCHIP_PRESET_VERSION) {
            data = data.withBundledChocochip(context.bundledChocochipPreset())
        }
        if (indexed && (data.bundledMioCardVersion < 8 || data.bundledCardsVersion < BUNDLED_CARDS_VERSION || existing.bundledMioAvatarVersion < 1)) data = complete(data)
        if (data.bundledMioAvatarVersion < 1) {
            val avatar = context.assets.open("avatar-presets/cover-01.jpg").use { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) }
            data = data.withBundledMioAvatar(avatar)
        }
        data = data.withBundledMioCard()
        if (data.bundledCardsVersion < BUNDLED_CARDS_VERSION) data = data.withBundledCards(context.bundledCards())
        val recovered = LongMemory.recover(data)
        if (!indexed || recovered != existing) persist(recovered)
        val config = settings.first()
        if (config.channels.isEmpty()) {
            val channel = AiChannel(id = if (config.baseUrl.contains("api.deepseek.com")) "deepseek" else "legacy", name = if (config.baseUrl.contains("api.deepseek.com")) "DeepSeek" else "原有自定义渠道", provider = if (config.baseUrl.contains("api.deepseek.com")) "deepseek" else "custom", baseUrl = config.baseUrl, model = config.model, temperature = config.temperature, topP = config.topP, maxTokens = config.maxTokens, contextChars = config.contextChars, reasoningEnabled = config.reasoningEnabled, deepSeek = config.deepSeek)
            val oldKey = secret("chat")
            if (oldKey.isNotBlank()) setSecret("channel_${channel.id}", oldKey)
            saveSettings(config.copy(channels = listOf(channel), activeChannelId = channel.id))
            setSecret("chat", "")
        }
    }
    private suspend fun updateUnlocked(block: (AppData) -> AppData) {
        val previous = current()
        val next = block(previous)
        if (next !== previous) persist(next)
    }
    suspend fun removeCover(image: String) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        lock.withLock {
            val current = current()
            val hash = image.hashCode()
            val cards = current.characters.map { item ->
                if (item.directoryOnly && item.directoryAvatarHash != hash) item else {
                    val full = if (item.directoryOnly) detail(item.id) else item
                    if (full.avatarPng == image) full.copy(avatarPng = "") else item
                }
            }
            persist(current.copy(avatarLibrary = current.avatarLibrary - image, characters = cards))
        }
    }
    suspend fun updateCard(id: String, transform: (Character) -> Character) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        lock.withLock {
            val current = current()
            val source = current.characters.first { it.id == id }
            val updated = transform(if (source.directoryOnly) detail(id) else source)
            require(updated.id == id && !updated.directoryOnly)
            persist(current.copy(characters = current.characters.map { if (it.id == id) updated else it }))
        }
    }
    suspend fun update(block: (AppData) -> AppData) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { lock.withLock { updateUnlocked(block) } }
    private fun AppData.readerOrigins() = stories.flatMap { story -> story.messages.map { PortableBackup.readerOrigin(it.id) } }.toSet()
    suspend fun exportBackup(output: java.io.OutputStream, password: String? = null) = lock.withLock {
        val snapshot = complete(current())
        val privateBytes = password?.let {
            PortableBackup.seal(PrivateBackup(emptyMap(), PortableBackup.snapshot(context, snapshot.readerOrigins())), it)
        }
        val config = settings.first()
        val file = java.io.File.createTempFile("verified-backup-", ".zip", context.cacheDir)
        try {
            file.outputStream().use { stream ->
                BackupArchive.write(stream, snapshot, config, privateBytes) { name -> java.io.File(context.filesDir, "reading-fonts/$name") }
            }
            file.inputStream().use { stream -> BackupArchive.read(stream, context.cacheDir) }.use { staged ->
                check(staged.data == snapshot && staged.settings == config) { "角色、聊天或存档备份校验失败" }
            }
            output.use { target -> file.inputStream().use { it.copyTo(target) } }
        } finally { file.delete() }
    }
    suspend fun restoreBackup(incoming: StagedBackup, password: String = "") = lock.withLock {
        val portable = incoming.privateFile?.let { PortableBackup.open(it.readBytes(), password) }
        val previousOrigins = portable?.let { PortableBackup.snapshot(context, current().readerOrigins() + it.origins.keys) }.orEmpty()
        val oldDocument = complete(current())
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
            val config = incoming.settings?.let { restored ->
                // A restored endpoint must not silently inherit a local credential for another host.
                val localUrls = oldSettings.channels.associate { it.id to it.baseUrl }
                suspend fun safeUrl(id: String, url: String): String {
                    if (secret("channel_$id").isBlank()) return url
                    return localUrls[id] ?: oldSettings.baseUrl.takeIf { id == oldSettings.activeChannelId }
                        ?: error("备份渠道与本机密钥冲突，请先检查 AI 连接")
                }
                restored.copy(
                    channels = restored.channels.map { it.copy(baseUrl = safeUrl(it.id, it.baseUrl)) },
                    baseUrl = safeUrl(restored.activeChannelId, restored.baseUrl),
                    summaryUrl = if (secret("summary").isBlank()) restored.summaryUrl else oldSettings.summaryUrl,
                    embeddingUrl = if (secret("embedding").isBlank()) restored.embeddingUrl else oldSettings.embeddingUrl,
                    readingFonts = restored.readingFonts.map { font -> font.copy(fileName = remap.getValue(font.fileName)) }
                )
            }
            val migrated = incoming.data.withCurrentBundledPreset(context.bundledRongPreset(), context.bundledMeowssiahPreset())
                .withMoonCheese(context).withBundledChocochip(context.bundledChocochipPreset())
                .withBundledMioAvatar(context.assets.open("avatar-presets/cover-01.jpg").use { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) })
                .let { data -> if (data.bundledCardsVersion >= BUNDLED_CARDS_VERSION) data else data.withBundledCards(context.bundledCards()) }
            persist(LongMemory.recover(migrated.withBundledMioCard()))
            config?.let { saveSettings(it) }
            portable?.let {
                val changes = previousOrigins.keys.associateWith { emptyMap<String,String>() } + it.origins
                PortableBackup.restore(context, changes)
                // Credentials are device-local, even when reading an older archive.
            }
            cached = null
        } catch (error: Exception) {
            if (portable != null) PortableBackup.restore(context, portable.origins.keys.associateWith { emptyMap<String,String>() } + previousOrigins)
            persist(oldDocument); saveSettings(oldSettings)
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
        val encrypted = encryptSecret(value)
        preferences.edit { it[stringPreferencesKey("secret_$name")] = encrypted }
    }
    private fun encryptSecret(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("mios_room_api", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("mios_room_api", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
}
