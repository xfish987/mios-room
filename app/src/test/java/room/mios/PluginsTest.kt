package room.mios

import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test

class PluginsTest {
    private fun asset(name: String) = listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name")).first { it.isFile }

    @Test fun registryDefaultsOverridesAndOldSettings() {
        val settings = codec.decodeFromString<Settings>("{}")
        assertTrue(settings.pluginStates.isEmpty())
        assertEquals(listOf("witch-paintbox", "card-regex", "card-ui", "tavern-helper", "shujuku", "twintail", "prompt-template", "mvu", "stscript", "remote-assets"), PluginManifests.builtIns.map { it.id })
        PluginManifests.builtIns.forEach { assertEquals(it.defaultEnabled, PluginManifests.enabled(settings, it.id)) }
        val off = settings.copy(pluginStates = mapOf("remote-assets" to false, "mvu" to true))
        assertFalse(PluginManifests.enabled(off, "remote-assets"))
        assertTrue(PluginManifests.enabled(off, "mvu"))
        assertFalse(PluginManifests.enabled(off, "unknown"))
        assertEquals(off, codec.decodeFromString<Settings>(codec.encodeToString(off)))
        assertTrue(codec.decodeFromString<Character>("{}").tavernHelperScripts.isEmpty())
    }

    @Test fun realCardsKeepHelperScriptsOnExportIncludingBundledCards() {
        listOf("v3.3.5", "v5.5.7").forEach { version ->
            val card = CharacterCards.read(asset("cards/$version.json").readBytes())
            assertTrue(card.tavernHelperScripts.isNotEmpty())
            assertTrue(PluginManifests.cardScripts(card, Settings()).isNotEmpty())
            assertTrue(PluginManifests.cardScripts(card, Settings(pluginStates = mapOf("tavern-helper" to false))).isEmpty())
            listOf(card, card.copy(cardData = JsonObject(emptyMap()))).forEach {
                assertEquals(it.tavernHelperScripts, CharacterCards.read(CharacterCards.json(it).toByteArray()).tavernHelperScripts)
            }
        }
    }

    @Test fun exportPreservesOtherHelperKeysAndFiltersDisabledAndNonScripts() {
        val card = CharacterCards.read("""{"name":"test","extensions":{"other":1,"tavern_helper":{"flag":true,"scripts":[{"type":"script","content":"yes"},{"type":"script","enabled":false,"content":"no"},{"type":"folder","scripts":[{"type":"script","content":"nested"}]},{"type":"folder","enabled":false,"children":[{"type":"script","content":"off"}]}]}}}""".toByteArray())
        assertEquals(listOf("yes", "nested"), PluginManifests.cardScripts(card, Settings()))
        val extensions = codec.parseToJsonElement(CharacterCards.json(card)).jsonObject["data"]!!.jsonObject["extensions"]!!.jsonObject
        assertTrue(extensions["tavern_helper"]!!.jsonObject.bool("flag"))
        assertEquals(1, extensions.num("other"))
    }

    @Test fun upgradeAddsOnlyMissingScriptsWithoutRestoringDeletedCards() {
        val scripts = listOf(buildJsonObject { put("type", "script"); put("content", "hello") })
        val bundled = Character(id = "a", name = "original", tavernHelperScripts = scripts)
        val existing = bundled.copy(name = "edited", tavernHelperScripts = emptyList())
        val data = AppData(characters = listOf(existing), bundledCardsVersion = 1)
        val upgraded = data.withBundledCards(listOf(bundled, bundled.copy(id = "deleted")))
        assertEquals(listOf(existing.copy(tavernHelperScripts = scripts)), upgraded.characters)
        assertEquals(upgraded, upgraded.withBundledCards(listOf(bundled)))
        val custom = existing.copy(tavernHelperScripts = listOf(buildJsonObject { put("content", "custom") }))
        assertEquals(custom, data.copy(characters = listOf(custom)).withBundledCards(listOf(bundled)).characters.single())
    }

    @Test fun remoteCspIsOptInAndPreservesImageUrls() {
        listOf(false, true).forEach { remote ->
            val html = ReaderDocument.html("<img src=\"https://example.org/card.png\">", ReadingProfile(), allowRemote = remote)
            val doc = Jsoup.parse(html)
            val csp = doc.selectFirst("meta[http-equiv=Content-Security-Policy]")!!.attr("content")
            listOf("img", "connect", "script", "style", "font", "media", "worker").forEach { type ->
                val sources = csp.split(';').first { it.trim().startsWith("$type-src ") }.trim().split(' ')
                assertEquals("$type remote=$remote", remote, "https:" in sources)
            }
            assertEquals("https://example.org/card.png", doc.selectFirst("img")!!.attr("src"))
            assertTrue(csp.contains("frame-src 'none'"))
        }
    }

    @Test fun modulesAreOptInEscapedAndFollowBridge() {
        assertFalse(ReaderDocument.html("hello", ReadingProfile()).contains("data-mio-plugin"))
        val doc = Jsoup.parse(ReaderDocument.html("<script>window.panel=true</script>", ReadingProfile(), "window.bridge=true", moduleScripts = listOf("const text='</ScRiPt><div id=bad>';")))
        val scripts = doc.select("script")
        val bridge = scripts.indexOfFirst { it.id() == "mio-tavern-bridge" }
        val module = scripts.indexOfFirst { it.attr("data-mio-plugin") == "card" }
        assertTrue(bridge >= 0 && module > bridge)
        assertTrue(scripts.indexOfFirst { it.data().contains("window.panel") } > bridge)
        assertEquals("module", scripts[module].attr("type"))
        assertTrue(scripts[module].data().contains("<\\/script"))
        assertNull(doc.getElementById("bad"))
    }

    @Test fun bridgePluginStatesHideDisabledMvuData() {
        val message = Message(role = "assistant", text = "<update>[{\"op\":\"add\",\"path\":\"/x\",\"value\":1}]</update>")
        val story = Story(characterId = "c", title = "t", messages = listOf(message))
        val json = codec.parseToJsonElement(TavernBridge.json(story, message, Character(), null, Settings(pluginStates = mapOf("mvu" to false)))).jsonObject
        assertEquals(PluginManifests.builtIns.size, json["plugins"]!!.jsonObject.size)
        assertFalse(json["plugins"]!!.jsonObject.bool("shujuku"))
        assertTrue(PluginManifests.enabled(Settings(), "shujuku", story.copy(memoryEnabled = true)))
        assertFalse(PluginManifests.enabled(Settings(memoryEnabled = true), "shujuku", story.copy(memoryEnabled = false)))
        assertFalse(json["plugins"]!!.jsonObject.bool("mvu"))
        assertTrue(json["variables"]!!.jsonObject.isEmpty())
        assertTrue(json["messages"]!!.jsonArray[0].jsonObject["data"]!!.jsonObject["stat_data"]!!.jsonObject.isEmpty())
        ToastLedger.clear()
        ToastLedger.record(story.id, "引擎已挂载")
        val changed = codec.parseToJsonElement(TavernBridge.json(story, message, Character(), null, Settings())).jsonObject
        assertEquals(listOf("引擎已挂载"), changed["recentToasts"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test fun cardScriptsMountOnlyOnPagesThatCarryCardMarkup() {
        val card = CharacterCards.read(asset("cards/v3.3.5.json").readBytes())
        assertTrue(PluginManifests.mountsCardScripts(card, Settings(), hasCardMarkup = true, streaming = false).isNotEmpty())
        assertTrue(PluginManifests.mountsCardScripts(card, Settings(), hasCardMarkup = false, streaming = false).isEmpty())
        assertTrue(PluginManifests.mountsCardScripts(card, Settings(), hasCardMarkup = true, streaming = true).isEmpty())
        assertTrue(PluginManifests.mountsCardScripts(card, Settings(pluginStates = mapOf("tavern-helper" to false)), hasCardMarkup = true, streaming = false).isEmpty())
    }

    @Test fun toastLedgerQuietsRepeatsWithinAStoryOnly() {
        ToastLedger.clear()
        assertFalse("v1 挂载完成" in ToastLedger.recent("s1"))
        ToastLedger.record("s1", "v1 挂载完成", now = 1_000)
        assertTrue("v1 挂载完成" in ToastLedger.recent("s1", now = 2_000))
        assertFalse("v1 挂载完成" in ToastLedger.recent("s2", now = 2_000))
        assertFalse("v1 挂载完成" in ToastLedger.recent("s1", now = 1_000 + ToastLedger.WINDOW_MS + 1))
        ToastLedger.record("s1", "   ", now = 3_000)
        assertTrue(ToastLedger.recent("s1", now = 3_001).isEmpty())
    }

    @Test fun bridgeAssetRetainsInterpreterAndNarrowHostMarkers() {
        val js = asset("tavern-bridge.js").readText()
        listOf("send", "sendas", "sys", "comment", "trigger", "gen", "continue", "setinput", "setvar", "getvar", "addvar", "incvar", "decvar", "echo", "pass", "delay", "random", "pick", "message", "messages", "delete", "hide", "unhide").forEach { assertTrue("Missing /$it", js.contains("case \"$it\"")) }
        listOf("if", "else", "endif").forEach { assertTrue(js.contains("cmd === \"$it\"")) }
        listOf("D.plugins", "D.recentToasts", "TavernHelper", "getContext", "writeVariables", "substitudeMacros", "getLorebookEntries").forEach { assertTrue(js.contains(it)) }
    }
}
