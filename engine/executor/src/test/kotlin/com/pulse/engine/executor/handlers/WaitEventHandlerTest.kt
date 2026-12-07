package com.pulse.engine.executor.handlers

import org.junit.jupiter.api.Test
import kotlin.test.*

class WaitEventHandlerTest {
    @Test
    fun `wait event suspends with timeout resume`() {
        val handler = WaitEventHandler()
        val result = handler.execute(
            mapOf("event_type" to "distribution.callback", "timeout_seconds" to 300),
            mutableMapOf()
        ).block()

        assertNotNull(result)
        assertTrue(result!!.suspend, "wait-event should suspend")
        assertEquals(300L, result.resumeAfterSeconds)
        assertEquals(mapOf("action" to "timeout", "timeout" to true), result.resumeInput)
        assertEquals("distribution.callback", result.output["waiting_for_event"])
        assertEquals(300L, result.output["wait_timeout_seconds"])
    }

    @Test
    fun `wait event without event_type returns failed`() {
        val handler = WaitEventHandler()
        val result = handler.execute(
            mapOf("timeout_seconds" to 300),
            mutableMapOf()
        ).block()
        assertNotNull(result!!.error)
    }

    @Test
    fun `wait event without timeout returns failed`() {
        val handler = WaitEventHandler()
        val result = handler.execute(
            mapOf("event_type" to "test.event"),
            mutableMapOf()
        ).block()
        assertNotNull(result!!.error)
    }
}
