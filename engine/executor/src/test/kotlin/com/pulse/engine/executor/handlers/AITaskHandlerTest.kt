package com.pulse.engine.executor.handlers

import com.pulse.engine.executor.FakeLLMClient
import org.junit.jupiter.api.Test
import kotlin.test.*

class AITaskHandlerTest {
    @Test
    fun `ai task calls llm and stores result in context`() {
        val fake = FakeLLMClient("审核通过")
        val handler = AITaskHandler(fake)
        val context = mutableMapOf<String, Any?>()
        val result = handler.execute(
            mapOf("system_prompt" to "你是内容审核员", "user_prompt_template" to "审核这段内容"),
            context
        ).block()

        assertNotNull(result)
        assertFalse(result!!.suspend)
        assertEquals("executed", result.output["ai_status"])
        assertEquals("审核通过", result.output["ai_result"])
        assertEquals("审核通过", context["ai_result"])
        assertEquals("你是内容审核员", fake.lastSystemPrompt)
        assertEquals("审核这段内容", fake.lastUserPrompt)
    }

    @Test
    fun `node type is ai-task`() {
        assertEquals("ai-task", AITaskHandler(FakeLLMClient()).nodeType())
    }
}
