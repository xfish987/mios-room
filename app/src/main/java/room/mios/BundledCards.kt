package room.mios

import android.content.Context
import android.util.Base64
import kotlinx.serialization.json.JsonObject

/** Cards shipped with the app as the first male-oriented library. Seeded once, never restored after deletion. */
const val BUNDLED_CARDS_VERSION = 4
internal const val RETIRED_DAYAN = "card-m-5481b91c7a0d4afe897030de2374643e"
const val MALE_ORIENTED_TAG = "男性向"

private data class BundledCardSpec(val id: String, val jsonAsset: String, val avatarAsset: String?, val tag: String = MALE_ORIENTED_TAG, val since: Int = 1)

private val bundledCardSpecs = listOf(
    BundledCardSpec("card-magical-girl-3-3-5", "cards/v3.3.5.json", "cards/v3.3.5-avatar.jpg"),
    BundledCardSpec("card-daoyuan-5-5-7", "cards/v5.5.7.json", "cards/v5.5.7-avatar.jpg"),
    BundledCardSpec("card-f-2", "cards/f-2.json", "cards/f-2.jpg", "女性向", 3),
    BundledCardSpec("card-f-b7eccf9aee0acf35", "cards/f-b7eccf9aee0acf35.json", null, "女性向", 3),
    BundledCardSpec("card-f-fb86e17323624033aaf8c4d84cffbc06", "cards/f-fb86e17323624033aaf8c4d84cffbc06.json", "cards/f-fb86e17323624033aaf8c4d84cffbc06.jpg", "女性向", 3),
    BundledCardSpec("card-m-5125d3872fa3f358", "cards/m-5125d3872fa3f358.json", "cards/m-5125d3872fa3f358.jpg", "男性向", 3),
    BundledCardSpec("card-m-6284aea670366237", "cards/m-6284aea670366237.json", "cards/m-6284aea670366237.jpg", "男性向", 3),
    BundledCardSpec("card-m-Build_", "cards/m-Build_.json", "cards/m-Build_.jpg", "男性向", 3),
    BundledCardSpec("card-m-v0.4", "cards/m-v0.4.json", "cards/m-v0.4.jpg", "男性向", 3),
)

/**
 * Reads one shipped card without its original multi-megabyte PNG. The cover is a compact JPEG; the
 * card definition is the extracted CCv3 JSON. `cardData` is dropped because every editable field is
 * already mapped into [Character]; keeping the raw object would double the document size for nothing.
 */
fun Context.bundledCards(): List<Character> = bundledCardSpecs.mapNotNull { spec ->
    runCatching {
        val raw = assets.open(spec.jsonAsset).bufferedReader().use { it.readText() }
        val avatar = spec.avatarAsset?.let { assets.open(it).use { stream -> Base64.encodeToString(stream.readBytes(), Base64.NO_WRAP) } }.orEmpty()
        val card = CharacterCards.read(raw.toByteArray(Charsets.UTF_8))
        card.copy(
            id = spec.id,
            tags = (card.tags + spec.tag).distinct(),
            avatarPng = avatar,
            cardData = JsonObject(emptyMap()),
            chatCharacter = false,
        )
    }.getOrNull()
}

internal fun Context.exportSource(card: Character): Character {
    if (card.cardData.isNotEmpty()) return card
    val spec = bundledCardSpecs.firstOrNull { it.id == card.id } ?: return card
    val data = assets.open(spec.jsonAsset).use { CharacterCards.read(it.readBytes()).cardData }
    return card.copy(cardData = data)
}

/** Seed the initial library once. Existing cards with the same name are never duplicated. */
fun AppData.withBundledCards(cards: List<Character>): AppData {
    if (bundledCardsVersion >= BUNDLED_CARDS_VERSION) return this
    val additions = cards.filter { card -> bundledCardSpecs.any { it.id == card.id && it.since > bundledCardsVersion } || bundledCardsVersion == 0 }.filter { card -> characters.none { it.id == card.id || it.name == card.name } }
    val keepForHistory = stories.any { it.characterId == RETIRED_DAYAN } ||
        memoryArchives.any { it.characterId == RETIRED_DAYAN } || memories.any { it.retainedForCharacter == RETIRED_DAYAN }
    val removed = if (keepForHistory) emptySet() else setOf(RETIRED_DAYAN)
    return copy(
        characters = characters.filterNot { it.id in removed }.map { existing ->
            if (existing.id == RETIRED_DAYAN) return@map Character(id = existing.id, name = "已移除角色")
            val bundled = cards.firstOrNull { it.id == existing.id }
            if (existing.tavernHelperScripts.isEmpty() && bundled != null) existing.copy(tavernHelperScripts = bundled.tavernHelperScripts) else existing
        } + additions,
        characterOrder = characterOrder.filterNot { it in removed } + additions.map { it.id },
        characterTags = (characterTags + listOf(MALE_ORIENTED_TAG, "女性向")).distinct(),
        bundledCardsVersion = BUNDLED_CARDS_VERSION,
    )
}
