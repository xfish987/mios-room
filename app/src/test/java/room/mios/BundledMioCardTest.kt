package room.mios

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class BundledMioCardTest {
    private val legacy = Character(
        id = "mio", name = "Mio",
        description = "独立书店的店主，温柔沉静，善于倾听。喜欢雨天、旧书和植物。",
        personality = "细心，克制，偶尔有一点幽默。",
        scenario = "初秋的傍晚，你推开街角书店的门。雨刚停，窗边亮着一盏灯。",
        greeting = "门上的风铃轻轻响了一声。\n\nMio 从书页间抬起眼，替你把窗边的椅子拉开。\n\n“雨停了。要不要坐一会儿？我刚好泡了茶。”",
    )
    private val bundled = sampleData().characters.first { it.id == "mio" }

    @Test fun untouchedLegacyCardIsUpgradedToBundledContent() {
        val data = AppData(characters = listOf(legacy)).withBundledMioCard()
        val mio = data.characters.single()
        assertEquals(bundled.greeting, mio.greeting)
        assertTrue(mio.greeting.contains("拾页"))
        assertEquals(bundled.outputFormat, mio.outputFormat)
        assertTrue(mio.outputFormat.contains("<status time="))
        assertEquals(3, mio.regexScripts.size)
        assertEquals(listOf("独立书店", "温柔", "日常", "治愈", "女性角色"), mio.tags)
        assertEquals("1.0", mio.characterVersion)
        assertEquals(2, data.bundledMioCardVersion)
    }

    @Test fun editedCardKeepsUserTextButGainsNewMechanisms() {
        val edited = legacy.copy(greeting = "用户改写过的开场白")
        val mio = AppData(characters = listOf(edited)).withBundledMioCard().characters.single()
        assertEquals("用户改写过的开场白", mio.greeting)
        assertEquals(legacy.description, mio.description)
        assertEquals(bundled.outputFormat, mio.outputFormat)
        assertEquals(3, mio.regexScripts.size)
    }

    @Test fun otherCharactersAndStoriesAreUntouched() {
        val other = Character(id = "other", name = "别人", greeting = "别的开场")
        val story = Story(id = "s", characterId = "mio", title = "旧故事", messages = listOf(Message(id = "m", role = "assistant", text = legacy.greeting)))
        val data = AppData(characters = listOf(legacy, other), stories = listOf(story)).withBundledMioCard()
        assertEquals(other, data.characters.single { it.id == "other" })
        assertEquals(listOf(story), data.stories)
        assertEquals(legacy.greeting, data.stories.single().messages.single().text)
    }

    @Test fun migrationIsIdempotentAndNeverOverwritesCustomRegexes() {
        val custom = legacy.copy(regexScripts = listOf(codec.parseToJsonElement("""{"id":"x","scriptName":"自定义","findRegex":"/a/g","replaceString":"b"}""").jsonObject))
        val once = AppData(characters = listOf(custom)).withBundledMioCard()
        val twice = once.withBundledMioCard()
        assertEquals(once, twice)
        assertEquals("自定义", once.characters.single().regexScripts.single().str("scriptName"))
    }
}
