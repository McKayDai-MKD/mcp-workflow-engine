package com.pulse.engine.executor.handlers

import org.junit.jupiter.api.Test
import kotlin.test.*

class TimerHandlerTest {
    @Test
    fun `timer suspends with resume after delay`() {
        val handler = TimerHandler()
        val result = handler.execute(
            mapOf("delay_seconds" to 60),
            mutableMapOf()
        ).block()

        assertNotNull(result)
        assertTrue(result!!.suspend, "timer should suspend")
        assertEquals(60L, result.resumeAfterSeconds)
        assertEquals(60L, result.output["timer_delay_seconds"])
        assertNull(result.resumeInput)
    }

    @Test
    fun `timer without delay fails`() {
        val handler = TimerHandler()
        val result = handler.execute(emptyMap(), mutableMapOf()).block()
        assertNotNull(result!!.error)
    }
}
