package room.mios

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class CardWritingTest {
    @Test fun scopeSelectionAndReplacementAreIndependent() {
        val card = Character(name = "old", book = buildJsonObject { put("name", "old") },
            regexScripts = listOf(buildJsonObject { put("scriptName", "old") }))
        val partial = setOf(ReplaceScope.ALL).toggleScope(ReplaceScope.BOOK).toggleScope(ReplaceScope.REGEX)
        assertEquals(setOf(ReplaceScope.BOOK, ReplaceScope.REGEX), partial)
        val updated = card.replaceCardText("old", "new", partial)
        assertEquals("old", updated.name)
        assertEquals("new", updated.book.str("name"))
        assertEquals("new", updated.regexScripts.single().str("scriptName"))
        assertEquals(setOf(ReplaceScope.ALL), partial.toggleScope(ReplaceScope.ALL))
        val onlyCard = card.replaceCardText("old", "new", setOf(ReplaceScope.CARD))
        assertEquals(card.copy(name = "new"), onlyCard)
    }

    @Test fun openingsAndDraftsSurviveStorageAndDeletion() {
        val card = Character(greeting = "first", alternateGreetings = listOf("two\n\nparagraphs", "third"),
            writingDrafts = mapOf("opening:1" to "discard", "opening:2" to "unfinished", "description" to "notes"))
        val loaded = codec.decodeFromString<Character>(codec.encodeToString(Character.serializer(), card))
        assertEquals("two\n\nparagraphs", loaded.writingField("opening:1"))
        assertEquals("unfinished", loaded.removeWritingDraft("opening", 1).writingDrafts["opening:1"])
        assertEquals("notes", loaded.removeWritingDraft("opening", 1).writingDrafts["description"])
        assertEquals(listOf("changed", "third"), loaded.withWritingField("opening:1", "changed").alternateGreetings)
    }

    @Test fun replaceIncludesBookTextAndPreservesIdentifiers() {
        val book = codec.parseToJsonElement("""{"entries":{"old":{"id":"old","keys":["old"],"content":"old old"}}}""").jsonObject
        val card = Character(id = "old", greeting = "old", book = book, alternateGreetings = listOf("old"),
            writingDrafts = mapOf("description" to "old"))
        val result = card.replaceCardText("old", "new")
        val entry = result.book["entries"]!!.jsonObject["old"]!!.jsonObject
        assertEquals("old", entry.str("id"))
        assertEquals("old", result.id)
        assertEquals(listOf("new"), entry.strings("keys"))
        assertEquals("new new", entry.str("content"))
        assertEquals("new", result.writingField("opening:1"))
        assertEquals("new", result.writingDrafts["description"])
    }
}
