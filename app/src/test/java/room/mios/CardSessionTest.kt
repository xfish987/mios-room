package room.mios

import kotlinx.serialization.json.*
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test

class CardSessionTest {
    private val character = Character(id = "c1", name = "Mio", description = "bookkeeper", greeting = "hello")
    private val story = Story(id = "s1", characterId = "c1", title = "story", messages = listOf(
        Message(id = "m1", role = "assistant", text = "hello", status = "complete"),
        Message(id = "m2", role = "user", text = "question", status = "complete"),
    ))

    @Test fun worldbookReadPreservesSparseAndDuplicateUidEntries() {
        val book = Json.parseToJsonElement("""{"entries":[{"uid":42},{"uid":42,"content":"second"},{"uid":0},{}]}""").jsonObject
        val result = Json.parseToJsonElement(TavernBridge.worldbookJson(character.copy(book = book)))
        val entries = result.jsonObject.getValue("entries").jsonObject
        assertEquals(setOf("42", "1", "0", "3"), entries.keys)
        assertEquals("second", entries.getValue("1").jsonObject.getValue("content").jsonPrimitive.content)
        entries.forEach { (key, value) -> assertEquals(key.toInt(), value.jsonObject.getValue("uid").jsonPrimitive.int) }
    }

    @Test fun eventsAreAnnouncedOnceAndStreamingFinishesAsReceived() {
        val states = CardSession.states(story.messages)
        assertEquals(listOf(CardSession.SessionEvent("received", 2)), CardSession.events(states, story.messages + Message(id = "m3", role = "assistant", text = "answer")))
        val streaming = story.messages + Message(id = "m3", role = "assistant", text = "", status = "running")
        assertTrue(CardSession.events(states, streaming).isEmpty())
        assertEquals(listOf(CardSession.SessionEvent("received", 2)), CardSession.events(CardSession.states(streaming), streaming.map { if (it.id == "m3") it.copy(text = "answer", status = "complete") else it }))
        assertEquals(listOf(CardSession.SessionEvent("sent", 2)), CardSession.events(states, story.messages + Message(id = "m4", role = "user", text = "next")))
        assertEquals("[]", CardSession.eventsJson(emptyList()))
        assertEquals("""[{"type":"received","messageId":2}]""", CardSession.eventsJson(listOf(CardSession.SessionEvent("received", 2))))
    }

    @Test fun hostAndRunnerDocumentsKeepTheParentFrameContract() {
        val host = CardSession.hostHtml("""{"storyId":"s1"}""", "window.bridge=true;", allowRemote = false)
        val doc = Jsoup.parse(host)
        val csp = doc.selectFirst("meta[http-equiv=Content-Security-Policy]")!!.attr("content")
        assertTrue(csp.contains("frame-src 'self'"))
        val frame = doc.selectFirst("iframe#mio-card-runner")!!
        assertEquals(CardSession.RUNNER_PATH, frame.attr("src"))
        assertTrue(doc.selectFirst("script#mio-tavern-bridge")!!.data().contains("window.bridge=true"))
        val runner = CardSession.runnerHtml("window.bridge=true;", listOf("const x='</script>';"), allowRemote = false)
        val script = Jsoup.parse(runner).selectFirst("script[data-mio-plugin=card]")!!
        assertTrue(script.data().contains("<\\/script"))
        assertTrue(runner.contains("window.parent.__MIO__"))
    }

    @Test fun sessionPayloadCarriesEnabledScriptTreesAndEntryToasts() {
        ToastLedger.clear()
        val token = ToastLedger.beginEntry("s1")
        ToastLedger.record("s1", "引擎已挂载")
        assertEquals(listOf("引擎已挂载"), ToastLedger.recent("s1", token))
        val scripts = listOf(buildJsonObject { put("type", JsonPrimitive("script")); put("name", JsonPrimitive("Zod")); put("content", JsonPrimitive("z.object({})")) })
        val card = character.copy(tavernHelperScripts = scripts)
        val json = codec.parseToJsonElement(TavernBridge.sessionJson(story, card, null, Settings(), 1)).jsonObject
        assertEquals(listOf("引擎已挂载"), json["recentToasts"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(card.id, json.getValue("characterData").jsonObject.getValue("avatar").jsonPrimitive.content)
        assertEquals("Zod", json["tavernScripts"]!!.jsonArray[0].jsonObject["name"]!!.jsonPrimitive.content)
        assertFalse(TavernBridge.json(story, story.messages[1], card, null).contains("tavernScripts"))
        ToastLedger.endEntry(token)
        assertFalse("引擎已挂载" in ToastLedger.recent("s1"))
    }

    @Test fun entryScopedToastLedgerAllowsOneLoadLinePerEntry() {
        ToastLedger.clear()
        val first = ToastLedger.beginEntry("s1")
        ToastLedger.record("s1", "挂载完成", now = 1_000)
        ToastLedger.record("s1", "挂载完成", now = 2_000)
        assertEquals(1, ToastLedger.recent("s1", first, now = 2_000).count { it == "挂载完成" })
        assertTrue(ToastLedger.recent("s1", "another-entry", now = 2_000).isEmpty())
        val second = ToastLedger.beginEntry("s1")
        ToastLedger.record("s1", "挂载完成", now = 3_000)
        assertEquals(1, ToastLedger.recent("s1", second, now = 3_000).count { it == "挂载完成" })
        ToastLedger.endEntry(second)
        ToastLedger.endEntry(first)
    }

    @Test fun sessionScriptsAreOneListPerStory() {
        val card = character.copy(tavernHelperScripts = listOf(
            buildJsonObject { put("type", JsonPrimitive("script")); put("name", JsonPrimitive("on")); put("content", JsonPrimitive("run()")) },
            buildJsonObject { put("type", JsonPrimitive("script")); put("enabled", JsonPrimitive(false)); put("content", JsonPrimitive("off()")) },
        ))
        assertEquals(listOf("run()"), PluginManifests.sessionScripts(card, Settings()))
        assertTrue(PluginManifests.sessionScripts(card, Settings(pluginStates = mapOf("tavern-helper" to false))).isEmpty())
    }

    @Test fun cardCommandsAreReadFromTheBridgeReport() {
        val commands = CardSession.parseCommands("""[{"name":"dymod","aliases":["workshop"],"help":"打开工坊"},{"name":"","help":"ignored"}]""")
        assertEquals(1, commands.size)
        assertEquals("dymod", commands[0].name)
        assertEquals(listOf("workshop"), commands[0].aliases)
        assertEquals("打开工坊", commands[0].help)
        assertEquals("/dymod · /workshop", commands[0].label)
        assertTrue(CardSession.parseCommands("not json").isEmpty())
        assertEquals("/only", CardCommand("only", emptyList(), "").label)
    }

    @Test fun injectedPromptsKeepDepthAndDropNothing() {
        val injected = CardSession.parseInjected("""{"prompts":[{"id":"a","position":"in_chat","depth":1,"role":"system","content":"格式"},{"id":"b","position":"none","content":"忽略"},{"id":"c","depth":0,"role":"narrator","content":"旁白"}]}""")
        assertEquals(2, injected.size)
        assertEquals(InjectedTurn(1, "system", "格式"), injected[0])
        assertEquals("system", injected[1].role)
        assertTrue(CardSession.parseInjected("{}").isEmpty())
        assertTrue(CardSession.parseInjected("""{"prompts":[{"content":"  "}]}""").isEmpty())
    }

    @Test fun injectionCollectorDeliversAndTimesOut() = kotlinx.coroutines.runBlocking {
        val injections = CardSession.GenerationInjections()
        val delivered = injections.collect { id -> injections.deliver("expired", emptyList()); injections.deliver(id, listOf(InjectedTurn(0, "system", "一次"))) }
        assertEquals(listOf(InjectedTurn(0, "system", "一次")), delivered)
        assertTrue(injections.collect(null).isEmpty())
    }
}
