package com.pulse.engine.executor.handlers

import org.junit.jupiter.api.Test
import kotlin.test.*

class StartHandlerTest {
    @Test
    fun `start handler returns success with default next`() {
        val handler = StartHandler()
        val result = handler.execute(emptyMap(), mutableMapOf()).block()
        assertEquals("default", result!!.next)
        assertFalse(result.suspend)
    }

    @Test
    fun `node type is start`() {
        assertEquals("start", StartHandler().nodeType())
    }
}
