package room.mios

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CharacterBindingsTest {
    @get:Rule val ui = createComposeRule()

    @Test fun boundCharacterAndFollowingCharacter() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        val vm = MioViewModel(app)
        val first = Story(characterId = "card-a", title = "角色绑定验证", presetId = BUNDLED_RONG_ID)
        val second = first.copy(id = newId(), characterId = first.characterId)
        val previous = vm.data.value
        val people = listOf(Persona(id = "a", name = "旅人"), Persona(id = "b", name = "记录员"))
        vm.updateData { it.copy(stories = listOf(first, second), personas = people, activePersonaId = "a",
            presets = listOf(Preset(id = BUNDLED_RONG_ID, name = "日常故事"), Preset(id = "alt", name = "冒险故事"))) }
        ui.waitUntil(10000) { vm.data.value.stories.firstOrNull()?.id == first.id }
        try {
            var presets by androidx.compose.runtime.mutableStateOf(false)
            ui.setContent {
                val data by vm.data.collectAsState()
                MioTheme { RoomBackdrop { data.stories.find { it.id == first.id }?.let { if (presets) PresetPickerScreen(it, data, vm) {} else PersonaPickerScreen(it, data, vm) {} } } }
            }
            fun menu(name: String) = ui.onNodeWithText(name).performTouchInput { longClick() }
            fun action(label: String) = ui.onNodeWithText(label).performClick()
            menu("记录员")
            action("绑定到此聊天")
            ui.waitUntil(5000) { vm.data.value.personaBindings[first.id] == "b" }
            ui.runOnIdle { presets = true }
            menu("冒险故事")
            action("绑定到此聊天")
            ui.waitUntil(5000) { vm.data.value.presetBindings[first.id] == "alt" }
            vm.activatePersona("a")
            vm.selectPreset(null, BUNDLED_RONG_ID)
            ui.waitUntil(5000) { vm.data.value.stories.last().presetId == BUNDLED_RONG_ID }
            assertEquals("alt", vm.data.value.stories.first().presetId)
            assertEquals("b", vm.data.value.stories.first().personaId)
            assertEquals("a", vm.data.value.stories.last().personaId)
            fun capture(name: String) {
                File(app.getExternalFilesDir(null), "$name.png").outputStream().use {
                    InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
            menu("冒险故事")
            capture("chat-preset-menu")
            action("解除此聊天绑定")
            ui.runOnIdle { presets = false }
            menu("记录员")
            capture("chat-persona-menu")
            action("解除此聊天绑定")
            ui.waitUntil(5000) { vm.data.value.stories.first().personaId == "a" }
            assertEquals(BUNDLED_RONG_ID, vm.data.value.stories.first().presetId)

        } finally { vm.updateData { previous } }
    }
}

