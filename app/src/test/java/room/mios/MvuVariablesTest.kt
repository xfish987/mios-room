package room.mios

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class MvuVariablesTest {
    private fun json(raw: String) = codec.parseToJsonElement(raw).jsonObject

    @Test fun readsJsonPatchFromUpdateBlock() {
        val text = """
            正文
            <UpdateVariable>
            <Analysis>变化</Analysis>
            <JSONPatch>
            [
              { "op": "replace", "path": "/主角/核心状态/人格状态", "value": "堕落" },
              { "op": "replace", "path": "/主角/快感状态/污染度", "value": 12 },
              { "op": "insert", "path": "/世界/动向/新的危机", "value": "魔物出现" },
              { "op": "insert", "path": "/主角/物品/-", "value": "魔杖" }
            ]
            </JSONPatch>
            </UpdateVariable>
        """.trimIndent()
        val variables = MvuVariables.merge(JsonObject(emptyMap()), text)
        assertEquals("堕落", variables["主角"]!!.jsonObject["核心状态"]!!.jsonObject["人格状态"]!!.jsonPrimitive.content)
        assertEquals(12, variables["主角"]!!.jsonObject["快感状态"]!!.jsonObject["污染度"]!!.jsonPrimitive.int)
        assertEquals("魔物出现", variables["世界"]!!.jsonObject["动向"]!!.jsonObject["新的危机"]!!.jsonPrimitive.content)
        assertEquals("魔杖", variables["主角"]!!.jsonObject["物品"]!!.jsonArray[0].jsonPrimitive.content)
    }

    @Test fun deltaRemoveMoveAndEscapedPaths() {
        val start = json("""{"主角":{"体力":{"当前":80,"最大":100},"物品":["剑","盾"]},"a/b":{"~key":1}}""")
        val text = """
            <UpdateVariable><JSONPatch>
            [
              { "op": "delta", "path": "/主角/体力/当前", "value": -15 },
              { "op": "move", "from": "/主角/物品/0", "path": "/主角/物品/1" },
              { "op": "remove", "path": "/a~1b/~0key" },
              { "op": "replace", "path": "/主角/体力/最大", "value": 120 }
            ]
            </JSONPatch></UpdateVariable>
        """.trimIndent()
        val variables = MvuVariables.merge(start, text)
        assertEquals(65, variables["主角"]!!.jsonObject["体力"]!!.jsonObject["当前"]!!.jsonPrimitive.int)
        assertEquals(120, variables["主角"]!!.jsonObject["体力"]!!.jsonObject["最大"]!!.jsonPrimitive.int)
        assertEquals("剑", variables["主角"]!!.jsonObject["物品"]!!.jsonArray[1].jsonPrimitive.content)
        assertTrue(variables["a/b"]!!.jsonObject.isEmpty())
    }

    @Test fun lowerCaseUpdateTagsAreSupported() {
        val text = "<update><JSONPatch>[{\"op\":\"replace\",\"path\":\"/世界/当前时间\",\"value\":\"清晨\"}]</JSONPatch></update>"
        val variables = MvuVariables.merge(JsonObject(emptyMap()), text)
        assertEquals("清晨", variables["世界"]!!.jsonObject["当前时间"]!!.jsonPrimitive.content)
    }

    @Test fun malformedBlockDoesNotBreakTheChat() {
        val start = json("""{"x":1}""")
        assertEquals(start, MvuVariables.merge(start, "<UpdateVariable><JSONPatch>[not json]</JSONPatch></UpdateVariable>"))
        assertEquals(start, MvuVariables.merge(start, "普通正文"))
    }

    @Test fun resolvesPersistedStateFirstAndFallsBackToHistory() {
        val history = Story(characterId = "c", title = "t", variables = JsonObject(emptyMap()), messages = listOf(
            Message(role = "assistant", text = "<UpdateVariable><JSONPatch>[{\"op\":\"replace\",\"path\":\"/阶段\",\"value\":\"幕间\"}]</JSONPatch></UpdateVariable>"),
        ))
        assertEquals("幕间", MvuVariables.resolved(history)["阶段"]!!.jsonPrimitive.content)
        val edited = history.copy(variables = json("""{"阶段":"战斗"}"""))
        assertEquals("战斗", MvuVariables.resolved(edited)["阶段"]!!.jsonPrimitive.content)
    }
}
