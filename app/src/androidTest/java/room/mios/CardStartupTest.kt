package room.mios

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class CardStartupTest {
    @Test fun migrateBothLegacyLayoutsAndReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val card = Character(name = "旧卡", greeting = "原开场白", originalCardBase64 = "c2FtcGxl",
            book = codec.parseToJsonElement("""{"entries":[{"content":"原世界书"}]}""") as kotlinx.serialization.json.JsonObject)
        for (separate in listOf(false, true)) {
            val name = "migration-test-${newId()}.db"
            try {
                val db = androidx.room.Room.databaseBuilder(context, MioDatabase::class.java, name).build()
                try {
                    val core = sampleData().copy(characters = if (separate) emptyList() else listOf(card))
                    db.local().save(LocalDocument(payload = codec.encodeToString(AppData.serializer(), core)))
                    if (separate) db.local().save(LocalDocument(2, codec.encodeToString(kotlinx.serialization.builtins.ListSerializer(Character.serializer()), listOf(card))))
                } finally { db.close() }
                repeat(2) {
                    LocalStore(context, name).use { store ->
                        store.initialize()
                        assertEquals(true, store.directory.first().characters.single { it.id == card.id }.directoryOnly)
                        assertEquals(card, store.loadCharacter(card.id))
                    }
                }
            } finally { context.deleteDatabase(name) }
        }
    }
    @Test fun reopenLibraryWithThirtyImageCards() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "startup-test-${newId()}.db"
        val photo = instrumentation.context.assets.open("reader-character.jpeg").use {
            java.util.Base64.getEncoder().encodeToString(it.readBytes())
        }
        val cards = List(30) { Character(name = "测试角色 $it", avatarPng = photo) }
        try {
            LocalStore(context, name).use { store ->
                store.initialize()
                store.update { it.copy(characters = it.characters + cards) }
            }
            repeat(3) {
                LocalStore(context, name).use { store ->
                    val start = android.os.SystemClock.elapsedRealtime()
                    store.initialize()
                    val loaded = store.directory.first()
                    android.util.Log.i("CardStartupQA", "initializeMs=" + (android.os.SystemClock.elapsedRealtime() - start))
                    assertEquals(cards.map { it.id }, loaded.characters.takeLast(cards.size).map { it.id })
                    check(loaded.characters.last().directoryOnly && loaded.characters.last().avatarPng.length < photo.length)
                    val open = System.nanoTime()
                    val selected = store.loadCharacter(cards.last().id)
                    val first = System.nanoTime()
                    check(store.loadCharacter(selected.id) === selected)
                    val second = System.nanoTime()
                    android.util.Log.i("CardStartupQA", "firstUs=" + (first-open)/1000 + " cachedUs=" + (second-first)/1000)
                    assertEquals(cards.last(), selected)
                    store.updateCard(selected.id) { it.copy(greeting = "changed") }
                    assertEquals("changed", store.loadCharacter(selected.id).greeting)
                    store.updateCard(selected.id) { selected }
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
