package room.mios

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class WorldBookTemplateTest {
    private fun vars(raw: String) = codec.parseToJsonElement(raw).jsonObject

    @Test fun rendersConditionsExpressionsAndTrimMarkers() {
        val template = """
            前文
            <%_ if (_.get(getvar('stat_data'), '阶段') === '战斗') { %>
            战斗提示：<%= _.get(getvar('stat_data'), '敌人.名称', '未知') %>
            <%_ } else { %>
            平时提示
            <%_ } _%>
            后文
        """.trimIndent()
        val battle = WorldBookTemplate.render(template, vars("""{"阶段":"战斗","敌人":{"名称":"魔物"}}"""))
        assertTrue(battle.contains("战斗提示：魔物"))
        assertFalse(battle.contains("平时提示"))
        assertFalse(battle.contains("<%"))
        val calm = WorldBookTemplate.render(template, vars("""{"阶段":"幕间"}"""))
        assertTrue(calm.contains("平时提示"))
        assertFalse(calm.contains("战斗提示"))
    }

    @Test fun initialLorebookFlagAndLodashHelpersWork() {
        val template = "<%_ if (getvar('initialized_lorebooks') !== undefined && _.has(stat_data, '主角.好感')) { %>好感 <%= _.get(stat_data, '主角.好感') %><%_ } _%>"
        assertEquals("好感 42", WorldBookTemplate.render(template, vars("""{"主角":{"好感":42}}""")).trim())
    }

    @Test fun brokenTemplateFallsBackToReadableProse() {
        val rendered = WorldBookTemplate.render("提示：<% invalid ( %>正文", JsonObject(emptyMap()))
        assertTrue(rendered.contains("提示："))
        assertTrue(rendered.contains("正文"))
        assertFalse(rendered.contains("<%"))
    }

    @Test fun realMagicGirlWorldBookCompilesAndLeavesNoTemplateTags() {
        val file = listOf(java.io.File("src/main/assets/cards/v3.3.5.json"), java.io.File("app/src/main/assets/cards/v3.3.5.json")).first { it.exists() }
        val card = codec.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
        val entries = card["data"]!!.jsonObject["character_book"]!!.jsonObject["entries"]!!.jsonArray.map { it.jsonObject["content"]?.jsonPrimitive?.content.orEmpty() }
        val started = System.nanoTime()
        val rendered = WorldBookTemplate.renderMany(entries, JsonObject(emptyMap()))
        val elapsed = (System.nanoTime() - started) / 1_000_000
        assertEquals(entries.size, rendered.size)
        rendered.filter { it.isNotBlank() }.forEach { assertFalse("leftover template tag", it.contains("<%")) }
        println("rendered ${entries.size} world-book entries in ${elapsed}ms")
    }
}
