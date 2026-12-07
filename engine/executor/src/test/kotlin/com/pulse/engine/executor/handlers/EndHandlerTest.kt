package com.pulse.engine.executor.handlers

import org.junit.jupiter.api.Test
import kotlin.test.*

class EndHandlerTest {
    @Test
    fun `end handler returns success`() {
        val handler = EndHandler()
        val result = handler.execute(emptyMap(), mutableMapOf()).block()
        assertNotNull(result)
        assertFalse(result!!.suspend)
    }

    @Test
    fun `node type is end`() {
        assertEquals("end", EndHandler().nodeType())
    }
}
