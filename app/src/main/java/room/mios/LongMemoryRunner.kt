package room.mios

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A local durable queue, driven only by an explicit AI action; never starts network work at app boot. */
class LongMemoryRunner(
    private val read: suspend () -> AppData,
    private val update: suspend ((AppData) -> AppData) -> Unit,
    private val settings: suspend () -> Settings,
    private val secret: suspend (String) -> String,
    private val chatBusy: () -> Boolean,
    private val jobsApi: AiClient = AiClient(),
    private val queryApi: AiClient = AiClient()
) {
    private val lock = Mutex()
    @Volatile private var paused = false
    private val queryCache = linkedMapOf<String, List<Float>>()
    fun pause() { paused = true; jobsApi.stop() }
    fun cancelQuery() = queryApi.stop()
    fun close() { pause(); queryApi.stop(); synchronized(queryCache) { queryCache.clear() } }

    suspend fun archive(storyId: String, force: Boolean = true) {
        val config = settings()
        withContext(Dispatchers.Default) { update { LongMemory.archive(it, storyId, config, force) } }
    }

    suspend fun organize(storyId: String, force: Boolean = true, retry: Boolean = false) = lock.withLock {
        paused = false
        archive(storyId, force)
        if (retry) update { data -> val a = data.stories.find { it.id == storyId }?.let { archiveId(it) }; data.copy(memorySegments = data.memorySegments.map { if ((a != null && it.archiveId.ifBlank { it.storyId } == a) && it.status in setOf("error", "pending")) it.copy(status = "pending", attempts = 0, nextRetry = 0, error = "") else it }) }
        // A segment that failed in this run is skipped for the rest of the run: the queue keeps moving
        // through the later segments, and the failed one waits for its own retry later.
        val skipped = mutableSetOf<String>()
        while (!paused && !chatBusy()) {
            val data = read(); val story = data.stories.find { it.id == storyId } ?: break
            val config = settings()
            if (!(story.memoryEnabled ?: config.memoryEnabled)) break
            val segment = data.characterSegments(story).filter { it.status in setOf("pending", "error") && it.attempts < 5 && it.nextRetry <= System.currentTimeMillis() && it.id !in skipped }.minByOrNull { it.created } ?: break
            val route = config.summaryRoute()
            val key = secret(route.keyName)
            if (key.isBlank() || route.model.isBlank()) {
                update { current -> current.copy(memorySegments = current.memorySegments.map { if (it.id == segment.id && it.status != "running") it.copy(error = "未配置总结模型或密钥，原文已保留") else it }) }
                break
            }
            val summaryConfig = config.copy(baseUrl = route.baseUrl, model = route.model)
            update { current -> current.copy(memorySegments = current.memorySegments.map { if (it.id == segment.id && it.status != "stale") it.copy(status = "running", attempts = it.attempts + 1, error = "") else it }) }
            try {
                val result = jobsApi.summarize(summaryConfig, key, segment.rawText)
                if (paused) throw IllegalStateException("paused")
                withContext(Dispatchers.Default) { update { LongMemory.applySummary(it, segment.id, result) } }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (!paused) skipped += segment.id
                update { current -> current.copy(memorySegments = current.memorySegments.map {
                    if (it.id != segment.id || it.status == "stale") it
                    else if (paused) it.copy(status = "pending", attempts = (it.attempts - 1).coerceAtLeast(0), error = "已暂停，原文已保留", nextRetry = 0)
                    else it.copy(status = "error", error = "总结失败或格式未通过校验，原文已保留；本次已跳过，稍后重试。", nextRetry = System.currentTimeMillis() + minOf(60000L, 2000L * (1L shl (it.attempts - 1).coerceIn(0, 5))))
                }) }
            }
        }
        if (!paused && !chatBusy()) index(storyId)
    }

    suspend fun index(storyId: String) {
        while (!paused && !chatBusy()) {
            val data = read(); val config = settings(); val story = data.stories.find { it.id == storyId } ?: return
            if (!(story.memoryEnabled ?: config.memoryEnabled)) return
            val key = secret("embedding")
            if (key.isBlank()) return
            val candidates = data.characterMemories(story).filter { it.valid && !it.disabled && (data.retainedInArchive(it) || data.validArchiveSources(it.sources)) && (it.fingerprint != config.fingerprint() || it.vector.isEmpty() || it.vectorHash != LongMemory.contentHash(it)) }.take(3)
            if (candidates.isEmpty()) return
            val vectors = jobsApi.embeddings(config, key, candidates.map { it.title + "\n" + it.content })
            if (paused || settings().fingerprint() != config.fingerprint()) return
            update { current -> current.copy(memories = current.memories.map { memory ->
                val index = candidates.indexOfFirst { it.id == memory.id }
                val currentStory = current.stories.find { it.id == storyId }
                if (index >= 0 && currentStory != null && memory.archiveId.ifBlank { memory.storyId } == archiveId(currentStory) && memory.valid && !memory.disabled && (current.retainedInArchive(memory) || current.validArchiveSources(memory.sources)) && LongMemory.contentHash(memory) == LongMemory.contentHash(candidates[index])) memory.copy(vector = vectors[index], fingerprint = config.fingerprint(), vectorHash = LongMemory.contentHash(memory)) else memory
            }) }
        }
    }
    suspend fun rebuildIndex(storyId: String) = lock.withLock { paused = false; index(storyId) }

    suspend fun retrieve(storyId: String, query: String, beforeSequence: Long = Long.MAX_VALUE): Pair<MemoryRecall, String> {
        val config = settings(); val data = read(); val story = data.stories.find { it.id == storyId }
        if (story == null || !(story.memoryEnabled ?: config.memoryEnabled)) return MemoryRecall(emptyList(), emptyList(), 0) to "off"
        val cacheKey = LongMemory.hash(storyId + config.fingerprint() + query.takeLast(1800))
        var vector = synchronized(queryCache) { queryCache[cacheKey] }.orEmpty()
        var mode = if (vector.isNotEmpty()) "hybrid-cache" else "keyword"
        val hasVectors = data.characterMemories(story).any { it.valid && !it.disabled && it.fingerprint == config.fingerprint() && it.vector.isNotEmpty() }
        if (vector.isEmpty() && hasVectors && secret("embedding").isNotBlank()) {
            try {
                vector = queryApi.embedding(config, secret("embedding"), query.takeLast(1800), forQuery = true)
                mode = "hybrid"
                synchronized(queryCache) { if (queryCache.size >= 100) queryCache.remove(queryCache.keys.first()); queryCache[cacheKey] = vector }
            } catch (error: Exception) { if (error is CancellationException) throw error; mode = "keyword-timeout" }
        }
        val latest = read()
        return withContext(Dispatchers.Default) { LongMemory.recall(latest, storyId, query, vector, config.fingerprint(), minOf(config.memoryTokenBudget, config.contextChars / 2), beforeSequence) } to mode
    }
}
