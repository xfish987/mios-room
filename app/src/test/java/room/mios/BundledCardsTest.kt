package room.mios

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class BundledCardsTest {
    private fun card(id: String, name: String) = Character(id = id, name = name, tags = listOf("魔法少女"))

    @Test fun seedingAddsMaleOrientedTagOnceAndKeepsOrder() {
        val empty = AppData()
        val seeded = empty.withBundledCards(listOf(card("a", "甲").copy(tags = listOf("男性向")), card("b", "乙").copy(tags = listOf("女性向"))))
        assertEquals(2, seeded.characters.size)
        assertEquals(listOf("甲", "乙"), seeded.characters.map { it.name })
        assertEquals(listOf(listOf("男性向"), listOf("女性向")), seeded.characters.map { it.tags })
        assertEquals(setOf("男性向", "女性向"), seeded.characterTags.toSet())
        assertEquals(listOf("a", "b"), seeded.characterOrder)
        assertEquals(BUNDLED_CARDS_VERSION, seeded.bundledCardsVersion)
        assertEquals(seeded, seeded.withBundledCards(listOf(card("c", "丙"))))
    }

    @Test fun existingCardsAreNotDuplicated() {
        val existing = AppData(characters = listOf(card("custom", "甲")), characterTags = listOf("自定义"))
        val seeded = existing.withBundledCards(listOf(card("a", "甲").copy(tags = listOf("男性向")), card("b", "乙").copy(tags = listOf("女性向"))))
        assertEquals(listOf("custom", "b"), seeded.characters.map { it.id })
        assertTrue(MALE_ORIENTED_TAG in seeded.characterTags)
        assertTrue("自定义" in seeded.characterTags)
    }

    @Test fun bridgeJsonExposesMessagesVariablesAndSwipes() {
        val story = Story(
            id = "s", characterId = "c", title = "t", variables = JsonObject(mapOf("进程" to kotlinx.serialization.json.JsonObject(mapOf("阶段" to kotlinx.serialization.json.JsonPrimitive("幕间"))))),
            messages = listOf(Message(role = "assistant", text = "欢迎")),
        )
        val character = Character(id = "c", name = "道渊", greeting = "第一条", alternateGreetings = listOf("第二条"))
        val raw = TavernBridge.json(story, story.messages[0], character, Persona(name = "我"))
        val json = codec.parseToJsonElement(raw).jsonObject
        assertEquals(0, json["messageIndex"]!!.jsonPrimitive.int)
        assertEquals("幕间", json["variables"]!!.jsonObject["进程"]!!.jsonObject["阶段"]!!.jsonPrimitive.content)
        assertEquals("第一条", json["swipes"]!!.jsonArray[0].jsonPrimitive.content)
        assertEquals("第二条", json["swipes"]!!.jsonArray[1].jsonPrimitive.content)
        assertEquals("欢迎", json["messages"]!!.jsonArray[0].jsonObject["message"]!!.jsonPrimitive.content)
    }
}
