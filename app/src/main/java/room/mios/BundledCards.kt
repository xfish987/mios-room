package room.mios

import android.content.Context
import android.util.Base64
import kotlinx.serialization.json.JsonObject

/** Cards shipped with the app as the first male-oriented library. Seeded once, never restored after deletion. */
const val BUNDLED_CARDS_VERSION = 2
const val MALE_ORIENTED_TAG = "男性向"

private data class BundledCardSpec(val id: String, val jsonAsset: String, val avatarAsset: String)

private val bundledCardSpecs = listOf(
    BundledCardSpec("card-magical-girl-3-3-5", "cards/v3.3.5.json", "cards/v3.3.5-avatar.jpg"),
    BundledCardSpec("card-daoyuan-5-5-7", "cards/v5.5.7.json", "cards/v5.5.7-avatar.jpg"),
)

/**
 * Reads one shipped card without its original multi-megabyte PNG. The cover is a compact JPEG; the
 * card definition is the extracted CCv3 JSON. `cardData` is dropped because every editable field is
 * already mapped into [Character]; keeping the raw object would double the document size for nothing.
 */
fun Context.bundledCards(): List<Character> = bundledCardSpecs.mapNotNull { spec ->
    runCatching {
        val raw = assets.open(spec.jsonAsset).bufferedReader().use { it.readText() }
        val avatar = assets.open(spec.avatarAsset).use { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) }
        val card = CharacterCards.read(raw.toByteArray(Charsets.UTF_8))
        card.copy(
            id = spec.id,
            tags = (card.tags + MALE_ORIENTED_TAG).distinct(),
            avatarPng = avatar,
            cardData = JsonObject(emptyMap()),
            chatCharacter = false,
        )
    }.getOrNull()
}

/** Seed the initial library once. Existing cards with the same name are never duplicated. */
fun AppData.withBundledCards(cards: List<Character>): AppData {
    if (bundledCardsVersion >= BUNDLED_CARDS_VERSION) return this
    val additions = (if (bundledCardsVersion == 0) cards else emptyList()).filter { card -> characters.none { it.id == card.id || it.name == card.name } }
        .map { card -> card.copy(tags = (card.tags + MALE_ORIENTED_TAG).distinct()) }
    return copy(
        characters = characters.map { existing ->
            val bundled = cards.firstOrNull { it.id == existing.id }
            if (existing.tavernHelperScripts.isEmpty() && bundled != null) existing.copy(tavernHelperScripts = bundled.tavernHelperScripts) else existing
        } + additions,
        characterOrder = characterOrder + additions.map { it.id },
        characterTags = (characterTags + MALE_ORIENTED_TAG).distinct(),
        bundledCardsVersion = BUNDLED_CARDS_VERSION,
    )
}
