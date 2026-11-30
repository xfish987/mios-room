package room.mios

import org.junit.Test
import org.junit.Assert.*

class LongMemoryTest {
    private fun data(messages: List<Message>) = AppData(characters = listOf(Character(id = "c")), stories = listOf(Story(id = "s", characterId = "c", title = "test", messages = messages)))
    private fun message(id: Int, text: String) = Message(id = "$id", role = "user", text = text, sequence = id.toLong())
    @Test fun deletingCardRemovesLiveAndRetainedMemoriesOnlyForItsOwner() {
        val keep = data(listOf(message(1, "保留")))
        val story = Story(id = "removed", characterId = "second", title = "删除")
        val full = keep.copy(characters = keep.characters + Character(id = "second"), stories = keep.stories + story,
            memories = listOf(Memory(storyId = story.id, content = "聊天"), Memory(storyId = "old", archiveId = "archive", content = "收藏")),
            memoryArchives = listOf(MemoryArchive(id = "archive", characterId = "second")),
            memoryRuns = listOf(MemoryRun(storyId = story.id, messageId = "m")))
        assertEquals(keep, full.withoutCharacters(setOf("second")))
    }
    @Test fun deletingOriginKeepsFavoritesInOwnersArchiveAfterRecovery() {
        val origin = Story(id = "source", characterId = "c", title = "第一段")
        val next = origin.copy(id = "next", memoryArchiveId = origin.id)
        val foreign = next.copy(id = "other", characterId = "other")
        val msg = message(42, "留下这一句")
        val row = Memory(storyId = origin.id, kind = "favorite", pinned = true, content = msg.text, sourceIds = listOf(msg.id), sources = listOf(LongMemory.source(msg)))
        val restored = LongMemory.recover(AppData(stories = listOf(origin.copy(messages = listOf(msg)), next, foreign), memories = listOf(row)).withoutConversation(origin.id))
        assertEquals(row.content, restored.characterMemories(next).single().content)
        assertTrue(restored.characterMemories(next).single().valid)
        assertEquals(listOf(row.id), LongMemory.recall(restored, next.id, "", emptyList(), "", 2000, 1).hits.map { it.id })
        assertTrue(LongMemory.recall(restored, foreign.id, "", emptyList(), "", 2000).hits.isEmpty())
        assertTrue(restored.characterMemories(foreign).isEmpty())
        assertEquals("c", restored.archiveOwner(origin.id))
    }
    @Test fun mixedLegacyArchiveSplitsWithoutLosingFavoritesOrAllowingCrossCharacterRecall() {
        val first = Story(characterId = "c1", title = "一", memoryArchiveId = "shared")
        val second = Story(characterId = "c2", title = "二", memoryArchiveId = "shared")
        val archive = MemoryArchive(id = "shared", name = "旧存档", storyId = first.id)
        val secret = Memory(storyId = first.id, archiveId = archive.id, kind = "favorite", pinned = true, content = "仅甲知道")
        val note = secret.copy(id = newId(), storyId = second.id, content = "仅乙知道")
        val old = AppData(stories = listOf(first, second), memoryArchives = listOf(archive), memories = listOf(secret, note))
        assertEquals(listOf(note.id), LongMemory.recall(old, second.id, "", emptyList(), "", 2000).hits.map { it.id })
        val migrated = LongMemory.recover(old)
        val split = migrated.stories.last()
        assertNotEquals(archive.id, split.memoryArchiveId)
        assertEquals(listOf(split.memoryArchiveId), migrated.characterArchives(split).map { it.id })
        assertEquals(listOf(note.id), migrated.characterMemories(split).map { it.id })
        assertEquals(listOf(secret.id), migrated.characterMemories(first).map { it.id })
        assertTrue(runCatching { mergeArchives(migrated, archive.id, split.memoryArchiveId) }.isFailure)
        assertEquals(migrated, LongMemory.recover(migrated))
    }

    @Test fun favoritesShareTheArchiveDeduplicateAndSurviveSourceInvalidation() {
        val msg = Message(role = "assistant", text = "周三去旧书店，记得带书。")
        val story = Story(characterId = "c", title = "会话", messages = listOf(msg), memoryArchiveId = "archive")
        val data = AppData(stories = listOf(story))
        val saved = LongMemory.favorite(data, story.id, msg, "旧书店")
        val favorite = saved.archiveMemories("archive").single()
        assertTrue(favorite.pinned)
        assertEquals("favorite", favorite.kind)
        assertEquals(listOf(msg.id), favorite.sourceIds)
        assertEquals(saved, LongMemory.favorite(saved, story.id, msg, "旧书店"))
        assertEquals(favorite.id, LongMemory.recall(saved, story.id, "无关问题", emptyList(), "", 2000).memories.single().id)
        val stale = LongMemory.invalidate(saved, story.id, msg.id)
        assertEquals("旧书店", stale.memories.single().content)
        assertTrue(LongMemory.recall(stale, story.id, "旧书店", emptyList(), "", 2000).memories.isEmpty())
    }

    @Test fun longUnicodeArchiveIsLosslessAndIdempotent() {
        val text = "兰花🌸与约定".repeat(1000)
        val archived = LongMemory.archive(data(listOf(message(1, text))), "s", Settings(memoryChunkChars = 800), true)
        val recovered = archived.memorySegments.joinToString("") { it.rawText.substringAfter('：').removeSuffix("\n") }
        assertEquals(text, recovered)
        assertTrue(archived.memorySegments.all { it.rawText.length <= 800 })
        assertEquals(archived, LongMemory.archive(archived, "s", Settings(memoryChunkChars = 800), true))
    }
    @Test fun automaticArchiveKeepsLastSixAndSkipsTinyHistory() {
        val tiny = data((1..8).map { message(it, "短句") })
        assertTrue(LongMemory.archive(tiny, "s", Settings()).memorySegments.isEmpty())
        val large = data((1..8).map { message(it, "长".repeat(1000)) })
        val archived = LongMemory.archive(large, "s", Settings(memoryChunkChars = 800))
        assertEquals(setOf("1", "2"), archived.memorySegments.flatMap { it.sources }.map { it.id }.toSet())
    }
    @Test fun factsRequireExactSourceAndChunkEvidenceAndLateResultsAreDiscarded() {
        val archived = LongMemory.archive(data(listOf(message(1, "我对花生过敏。"))), "s", Settings(), true)
        val id = archived.memorySegments.single().id
        val result = MemorySummary("饮食", "用户说对花生过敏", facts = listOf(
            SummaryFact("用户", "过敏", "花生", "statement", "1", "我对花生过敏。"),
            SummaryFact("用户", "过敏", "芝麻", "state", "1", "我对芝麻过敏。")))
        val completed = LongMemory.applySummary(archived, id, result)
        assertEquals(1, completed.memories.count { it.kind == "fact" })
        assertEquals(1, completed.memorySegments.single().rejectedFacts)
        val changed = archived.copy(stories = archived.stories.map { it.copy(messages = listOf(message(1, "我可以吃花生。"))) })
        val discarded = LongMemory.applySummary(changed, id, result)
        assertEquals("stale", discarded.memorySegments.single().status)
        assertTrue(discarded.memories.none { it.kind == "fact" })
        assertTrue(discarded.memories.none { it.valid })
    }
    @Test fun editInvalidatesVectorsAndRecoveryDoesNotRestartNetworkJobs() {
        val archived = LongMemory.archive(data(listOf(message(1, "我把钥匙交给小兰。"))), "s", Settings(), true)
        val withVectors = archived.copy(memories = archived.memories.map { it.copy(vector = listOf(1f, 0f), fingerprint = "space") }, memorySegments = archived.memorySegments.map { it.copy(status = "running") })
        assertEquals("pending", LongMemory.recover(withVectors).memorySegments.single().status)
        val invalid = LongMemory.invalidate(withVectors, "s", "1")
        assertTrue(invalid.memories.all { !it.valid && it.vector.isEmpty() })
        val reverted = LongMemory.archive(invalid, "s", Settings(), true)
        assertEquals(1, reverted.memorySegments.size)
        assertEquals("pending", reverted.memorySegments.single().status)
        assertTrue(reverted.memories.single().valid)
    }
    @Test fun fiveSummariesCreateChapterAndRevisionRebuildsIt() {
        var value = LongMemory.archive(data((1..5).map { message(it, "事".repeat(790)) }), "s", Settings(memoryChunkChars = 800), true)
        assertEquals(5, value.memorySegments.size)
        value.memorySegments.forEach { value = LongMemory.applySummary(value, it.id, MemorySummary("片段", "第${it.ordinal}段约定")) }
        val chapter = value.memories.single { it.kind == "chapter" && it.valid }
        assertEquals(5, chapter.segmentIds.size)
        val summary = value.memories.first { it.kind == "summary" }
        value = LongMemory.revise(value, summary.copy(content = "修订后的独特约定"))
        assertFalse(value.memories.first { it.id == chapter.id }.valid)
        assertTrue(value.memories.single { it.kind == "chapter" && it.valid }.content.contains("修订后的独特约定"))
    }
    @Test fun retrievalRespectsStoryDisableSourceTimeAndBudget() {
        val messages = listOf(message(1, "归还钥匙"), message(2, "密码4398"))
        val value = data(messages).let { d -> d.copy(memories = listOf(
            Memory(id = "one", storyId = "s", content = "归还钥匙", pinned = true, sources = listOf(LongMemory.source(messages[0]))),
            Memory(id = "later", storyId = "s", content = "密码4398", pinned = true, sources = listOf(LongMemory.source(messages[1]))),
            Memory(id = "other", storyId = "another", content = "归还钥匙", pinned = true),
            Memory(id = "disabled", storyId = "s", content = "归还钥匙", pinned = true, disabled = true))) }
        val recall = LongMemory.recall(value, "s", "钥匙密码", emptyList(), "", 1000, 2)
        assertEquals(listOf("one"), recall.hits.map { it.id })
        assertTrue(recall.tokens <= 1000)
        assertTrue(LongMemory.recall(value, "s", "钥匙", emptyList(), "", 1).hits.isEmpty())
    }

    @Test fun recallHonoursConfiguredLimit() {
        val story = Story(characterId = "c", title = "限流", messages = listOf(Message(role = "user", text = "暗号是青鸟", sequence = 1)))
        val memories = (1..20).map { i ->
            Memory(storyId = story.id, kind = "summary", title = "暗号 $i", content = "暗号是青鸟，第 $i 条", sourceIds = listOf(story.messages.first().id), sources = listOf(LongMemory.source(story.messages.first())))
        }
        val data = AppData(stories = listOf(story), memories = memories)
        val recall = LongMemory.recall(data, story.id, "暗号是什么", emptyList(), "", 100000, limit = 3)
        assertTrue(recall.hits.size in 1..3)
    }

    @Test fun archivesShareMemoriesAcrossStories() {
        val a = Story(characterId = "c", title = "A", messages = listOf(Message(role = "user", text = "我们约定用青鸟当暗号", sequence = 1)))
        val b = Story(characterId = "c", title = "B", messages = listOf(Message(role = "user", text = "你还记得暗号吗", sequence = 1)))
        val archive = MemoryArchive(id = "arc-1", name = "存档 1", storyId = a.id)
        val memory = Memory(storyId = a.id, archiveId = archive.id, kind = "summary", title = "暗号", content = "约定用青鸟当暗号", sourceIds = listOf(a.messages.first().id), sources = listOf(LongMemory.source(a.messages.first())))
        val data = AppData(stories = listOf(a.copy(memoryArchiveId = archive.id), b.copy(memoryArchiveId = archive.id)), memories = listOf(memory), memoryArchives = listOf(archive))
        val recall = LongMemory.recall(data, b.id, "暗号是什么", emptyList(), "", 100000, limit = 5)
        assertTrue(recall.hits.any { it.id == memory.id })
        assertEquals(1, data.archiveMemories(archive.id).size)
    }

    @Test fun legacyRecordsFallBackToStoryArchive() {
        val story = Story(characterId = "c", title = "旧")
        val memory = Memory(storyId = story.id, kind = "manual", title = "旧记忆", content = "旧记录")
        val data = AppData(stories = listOf(story), memories = listOf(memory))
        assertEquals(story.id, archiveId(story))
        assertEquals(1, data.archiveMemories(story.id).size)
    }

    @Test fun mergeArchivesDeduplicatesAndRebinds() {
        val a = Story(characterId = "c", title = "A", messages = listOf(Message(role = "user", text = "暗号青鸟", sequence = 1)))
        val b = Story(characterId = "c", title = "B", messages = listOf(Message(role = "user", text = "暗号青鸟", sequence = 1)))
        val arcA = MemoryArchive(id = "arc-a", name = "存档 1", storyId = a.id)
        val arcB = MemoryArchive(id = "arc-b", name = "存档 2", storyId = b.id)
        val dupA = Memory(storyId = a.id, archiveId = arcA.id, kind = "summary", title = "暗号", content = "约定青鸟")
        val dupB = Memory(storyId = b.id, archiveId = arcB.id, kind = "summary", title = "暗号", content = "约定青鸟")
        val onlyB = Memory(storyId = b.id, archiveId = arcB.id, kind = "manual", title = "只有 B", content = "B 的独有记忆")
        val data = AppData(stories = listOf(a.copy(memoryEnabled = true, memoryArchiveId = arcA.id), b.copy(memoryEnabled = true, memoryArchiveId = arcB.id)), memories = listOf(dupA, dupB, onlyB), memoryArchives = listOf(arcA, arcB))
        val merged = mergeArchives(data, arcB.id, arcA.id)
        assertEquals(1, merged.memoryArchives.size)
        assertEquals(2, merged.archiveMemories(arcA.id).size)
        assertEquals(arcA.id, merged.stories.first { it.id == b.id }.memoryArchiveId)
    }

    @Test fun removeArchiveDetachesStoriesAndRecords() {
        val story = Story(characterId = "c", title = "A", memoryEnabled = true, memoryArchiveId = "arc-a")
        val memory = Memory(storyId = story.id, archiveId = "arc-a", kind = "manual", title = "t", content = "c")
        val data = AppData(stories = listOf(story), memories = listOf(memory), memoryArchives = listOf(MemoryArchive(id = "arc-a", name = "存档 1")))
        val next = removeArchive(data, "arc-a")
        assertEquals(0, next.memories.size)
        assertEquals(0, next.memoryArchives.size)
        assertFalse(next.stories.single().memoryEnabled == true)
    }
}
