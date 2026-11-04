package room.mios

import org.junit.Assert.*
import org.junit.Test

class BundledMioAvatarTest {
    @Test fun existingInstallGetsOneConsistentMioPortrait() {
        val updated = sampleData().withBundledMioAvatar("fixed-mio-avatar")
        assertEquals("fixed-mio-avatar", updated.characters.single().avatarPng)
        assertEquals(updated.characters.single().id, updated.stories.single().characterId)
        assertEquals(updated, updated.withBundledMioAvatar("different-avatar"))
    }

    @Test fun migrationPreservesCustomPortraitsAndNeverAssignsMioToOtherCharacters() {
        val mio = Character(id = "mio", name = "Mio", avatarPng = "custom-mio")
        val other = Character(id = "other", name = "另一位伙伴")
        val data = AppData(characters = listOf(mio, other)).withBundledMioAvatar("fixed-mio-avatar")
        assertEquals(mio, data.characters.first())
        assertEquals(other, data.characters.last())
        assertTrue(AppData(characters = emptyList()).withBundledMioAvatar("fixed-mio-avatar").characters.isEmpty())
    }

    @Test fun clearingPortraitAfterMigrationIsRespected() {
        val migrated = sampleData().withBundledMioAvatar("fixed-mio-avatar")
        val cleared = migrated.copy(characters = migrated.characters.map { it.copy(avatarPng = "") })
        assertEquals(cleared, cleared.withBundledMioAvatar("fixed-mio-avatar"))
    }
}
