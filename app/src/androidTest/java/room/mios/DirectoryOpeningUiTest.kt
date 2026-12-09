package room.mios

import android.graphics.Bitmap
import android.util.Base64
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Rule
import org.junit.Test

class DirectoryOpeningUiTest {
    @get:Rule val ui = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun screenshot(name: String) {
        File(context.getExternalFilesDir(null), name).outputStream().use {
            ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun directoryLoadsOriginalCovers() {
        val cards = listOf("f-2.jpg" to "林间来信", "m-5125d3872fa3f358.jpg" to "夜色微光").map { (file, name) ->
            Character(name = name, avatarPng = context.assets.open("cards/$file").use { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) })
        }
        val data = AppData(characters = cards.map { it.directoryEntry() })
        ui.setContent { MioTheme {
            ContactsScreen(data, emptyList(), expanded = false, onToggleExpanded = {}, onImport = {}, onEdit = {},
                onChat = {}, onOpenChat = {}, onAvatarLibrary = {}, onChooseCover = {}, onReorder = {}, onUpdate = {},
                loadCharacter = { summary -> cards.first { it.id == summary.id } })
        } }
        ui.waitUntil(15000) { cards.all { ui.onAllNodesWithContentDescription(it.name).fetchSemanticsNodes().isNotEmpty() } }
        screenshot("directory-covers.png")
    }

    @Test fun jpegCoverAndEditedCardDataSurviveBothExports() {
        val source = context.assets.open("cards/m-Build_.json").use { CharacterCards.read(it.readBytes()) }
        val jpeg = context.assets.open("cards/m-Build_.jpg").use { it.readBytes() }
        val card = source.copy(name = "导出回读", greeting = "编辑后的开场白", avatarPng = Base64.encodeToString(jpeg, Base64.NO_WRAP))
        for (png in listOf(false, true)) {
            val file = File.createTempFile("export-check", if (png) ".png" else ".json", context.cacheDir)
            try {
                context.writeCharacterCard(android.net.Uri.fromFile(file), card, png)
                val restored = CharacterCards.read(file.readBytes())
                org.junit.Assert.assertEquals(card.name, restored.name)
                org.junit.Assert.assertEquals(card.greeting, restored.greeting)
                org.junit.Assert.assertEquals(card.book, restored.book)
                org.junit.Assert.assertEquals(card.regexScripts, restored.regexScripts)
                org.junit.Assert.assertEquals(card.tavernHelperScripts, restored.tavernHelperScripts)
                val cover = Base64.decode(restored.avatarPng, Base64.DEFAULT)
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(cover, 0, cover.size, bounds)
                org.junit.Assert.assertEquals(400, bounds.outWidth)
                org.junit.Assert.assertEquals(600, bounds.outHeight)
            } finally { file.delete() }
        }
    }

    @Test fun openingUsesReadingParagraphs() {
        val first = "窗外的雨刚刚停下。她把读到一半的书放回窗台，推开窗，让带着草木香气的风吹进屋里。"
        val second = "听见脚步声，她转过身来，给你留出了桌边的位置。"
        val character = Character(name = "小夏", openingBubbles = listOf(ChatTurn("assistant", first + "\n" + second)))
        val story = Story(characterId = character.id, title = "雨后", messages = character.openingMessages("我"))
        ui.setContent { MioTheme {
            ChatRoom(story, character, null, Settings(), Preset(), live = "", generating = false, draft = "", onDraft = {},
                chatMode = true, onSend = {}, onBack = {}, onMenu = {}, onOptions = {}, onMessage = {}, onVariant = { _, _ -> })
        } }
        ui.onNodeWithText(first, useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText(second, useUnmergedTree = true).assertIsDisplayed()
        screenshot("chat-opening.png")
    }
}
