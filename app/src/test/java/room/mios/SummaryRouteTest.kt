package room.mios

import org.junit.Assert.*
import org.junit.Test

class SummaryRouteTest {
    private fun channel(id: String, model: String, baseUrl: String = "https://$id.example/v1") =
        AiChannel(id = id, name = id, provider = "custom", baseUrl = baseUrl, model = model, models = listOf(model))

    @Test fun reuseModeFollowsTheActiveChannelUntilAModelIsPicked() {
        val config = Settings(channels = listOf(channel("ds", "deepseek-chat")), activeChannelId = "ds")
        assertEquals(SummaryRoute("https://ds.example/v1", "channel_ds", "deepseek-chat"), config.summaryRoute())
    }

    @Test fun pickedModelCanComeFromAnotherChannel() {
        val config = Settings(channels = listOf(channel("ds", "deepseek-chat"), channel("grok", "grok-4.6", "https://api.x.ai/v1")),
            activeChannelId = "ds", summaryChannelId = "grok", summaryChatModel = "grok-4.6")
        assertEquals(SummaryRoute("https://api.x.ai/v1", "channel_grok", "grok-4.6"), config.summaryRoute())
    }

    @Test fun pickedModelWithoutAChannelStaysOnTheChatConnection() {
        val config = Settings(baseUrl = "https://api.deepseek.com", model = "deepseek-chat", summaryChatModel = "deepseek-flash")
        assertEquals(SummaryRoute("https://api.deepseek.com", "channel_deepseek", "deepseek-flash"), config.summaryRoute())
    }

    @Test fun deletedChannelFallsBackToTheChatConnection() {
        val config = Settings(baseUrl = "https://api.deepseek.com", model = "deepseek-chat", channels = listOf(channel("ds", "deepseek-chat")),
            summaryChannelId = "gone", summaryChatModel = "deepseek-flash")
        assertEquals(SummaryRoute("https://api.deepseek.com", "channel_deepseek", "deepseek-flash"), config.summaryRoute())
    }

    @Test fun independentSummaryServiceUsesItsOwnUrlKeyAndModel() {
        val config = Settings(summaryUseChatModel = false, summaryUrl = "https://open.bigmodel.cn/api/paas/v4", summaryModel = "glm-4.6")
        assertEquals(SummaryRoute("https://open.bigmodel.cn/api/paas/v4", "summary", "glm-4.6"), config.summaryRoute())
    }

    @Test fun theDisplayedPromptIsTheOneSentToTheModel() {
        assertTrue(MEMORY_SUMMARY_PROMPT.contains("文学档案管理员"))
        assertTrue(MEMORY_SUMMARY_PROMPT.contains("仅输出 JSON"))
        assertTrue(MEMORY_SUMMARY_PROMPT.contains("\"title\""))
        assertTrue(MEMORY_SUMMARY_PROMPT.contains("\"events\""))
        assertTrue(MEMORY_SUMMARY_PROMPT.contains("\"facts\""))
        assertTrue(MEMORY_SUMMARY_PROMPT.contains("逐字摘引"))
        assertTrue(MEMORY_SUMMARY_PROMPT.contains("跳过重复巡查"))
        // One single-line system message: no newline may sneak into the request.
        assertFalse(MEMORY_SUMMARY_PROMPT.contains("\n"))
        assertTrue(MEMORY_SUMMARY_PROMPT.length < 1200)
    }
}
