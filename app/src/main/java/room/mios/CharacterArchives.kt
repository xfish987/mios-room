package room.mios

internal fun AppData.archiveOwner(id: String): String? {
    val archive = memoryArchives.firstOrNull { it.id == id } ?: return null
    return archive.characterId.ifBlank { stories.firstOrNull { it.id == archive.storyId }?.characterId.orEmpty() }.ifBlank { null }
}

internal fun AppData.characterArchives(story: Story) = memoryArchives.filter { archiveOwner(it.id) == story.characterId }

internal fun AppData.characterMemories(story: Story): List<Memory> {
    val ownStories = stories.filter { it.characterId == story.characterId }.mapTo(hashSetOf()) { it.id }
    val foreignMessages = stories.filter { it.characterId != story.characterId }.flatMap { it.messages }.mapTo(hashSetOf()) { it.id }
    return archiveMemories(archiveId(story)).filter { row ->
        (row.storyId in ownStories || (stories.none { it.id == row.storyId } && archiveOwner(row.archiveId) == story.characterId)) && row.sourceIds.none { it in foreignMessages } && row.sources.none { it.id in foreignMessages }
    }
}

internal fun AppData.characterSegments(story: Story): List<MemorySegment> {
    val ownStories = stories.filter { it.characterId == story.characterId }.mapTo(hashSetOf()) { it.id }
    return archiveSegments(archiveId(story)).filter { it.storyId in ownStories || (stories.none { s -> s.id == it.storyId } && archiveOwner(it.archiveId) == story.characterId) }
}

/** Partition older shared archives by the originating story. Keep the owner's archive ID stable. */
internal fun AppData.separateCharacterArchives(): AppData {
    val byStory = stories.associateBy { it.id }
    val partitions = mutableMapOf<Pair<String, String>, String>()
    val archives = mutableListOf<MemoryArchive>()
    for (archive in memoryArchives) {
        val originIds = buildSet {
            stories.filter { it.memoryArchiveId == archive.id }.forEach { add(it.id) }
            archiveMemories(archive.id).forEach { add(it.storyId) }
            archiveSegments(archive.id).forEach { add(it.storyId) }
        }
        val origins = originIds.mapNotNull(byStory::get).distinctBy { it.characterId }
        val owner = archive.characterId.ifBlank { byStory[archive.storyId]?.characterId ?: origins.firstOrNull()?.characterId.orEmpty() }
        archives += archive.copy(characterId = owner)
        for (story in origins.filter { it.characterId != owner }) {
            val split = archive.copy(id = newId(), storyId = story.id, characterId = story.characterId)
            archives += split
            partitions[archive.id to story.characterId] = split.id
        }
    }
    if (partitions.isEmpty()) return if (archives == memoryArchives) this else copy(memoryArchives = archives)
    fun partition(id: String, storyId: String) = partitions[id to byStory[storyId]?.characterId] ?: id
    return copy(memoryArchives = archives,
        stories = stories.map { it.copy(memoryArchiveId = partition(it.memoryArchiveId, it.id)) },
        memories = memories.map { it.copy(archiveId = partition(it.archiveId, it.storyId)) },
        memorySegments = memorySegments.map { it.copy(archiveId = partition(it.archiveId, it.storyId)) })
}

internal fun AppData.withoutConversation(id: String): AppData {
    val story = stories.find { it.id == id } ?: return this
    val ids = (memories.filter { it.storyId == id }.map { it.archiveId.ifBlank { id } } +
        memorySegments.filter { it.storyId == id }.map { it.archiveId.ifBlank { id } }).distinct()
    val archives = memoryArchives.map { archive ->
        if (archive.storyId == id && archive.characterId.isBlank()) archive.copy(characterId = story.characterId) else archive
    } + ids.filter { key -> memoryArchives.none { it.id == key } }.map { key ->
        MemoryArchive(id = key, name = story.title, storyId = id, characterId = story.characterId)
    }
    val owners = archives.associate { it.id to it.characterId }
    return copy(stories = stories.filterNot { it.id == id }, memoryArchives = archives,
        memories = memories.map { row ->
            if (row.storyId != id) return@map row
            val archive = row.archiveId.ifBlank { id }
            val verified = owners[archive] == story.characterId && row.valid &&
                LongMemory.validSources(story, row.sources) && row.sourceIds.all { source -> story.messages.any { it.id == source } }
            row.copy(archiveId = archive, valid = verified, retainedForCharacter = if (verified) story.characterId else "")
        },
        memorySegments = memorySegments.map { if (it.storyId == id) it.copy(archiveId = it.archiveId.ifBlank { id }, status = "stale") else it },
        memoryRuns = memoryRuns.filterNot { it.storyId == id })
}

internal fun AppData.retainedInArchive(row: Memory): Boolean =
    row.retainedForCharacter.isNotBlank() && row.retainedForCharacter == archiveOwner(row.archiveId) &&
        stories.none { it.id == row.storyId }

internal fun AppData.withoutCharacters(ids: Set<String>): AppData {
    val data = separateCharacterArchives()
    val storyIds = data.stories.filter { it.characterId in ids }.mapTo(hashSetOf()) { it.id }
    val archives = data.memoryArchives.filter { data.archiveOwner(it.id) in ids }.mapTo(hashSetOf()) { it.id }
    return data.copy(
        characters = data.characters.filterNot { it.id in ids },
        characterOrder = data.characterOrder.filterNot { it in ids },
        stories = data.stories.filterNot { it.id in storyIds },
        memoryArchives = data.memoryArchives.filterNot { it.id in archives },
        memories = data.memories.filterNot { it.storyId in storyIds || it.archiveId in archives || it.retainedForCharacter in ids },
        memorySegments = data.memorySegments.filterNot { it.storyId in storyIds || it.archiveId in archives },
        memoryRuns = data.memoryRuns.filterNot { it.storyId in storyIds }
    )
}
