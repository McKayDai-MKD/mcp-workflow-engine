package com.pulse.engine.executor.handlers

import org.junit.jupiter.api.Test
import kotlin.test.*

class ParallelHandlerTest {
    @Test
    fun `parallel handler starts branches successfully`() {
        val handler = ParallelHandler()
        val result = handler.execute(emptyMap(), mutableMapOf()).block()
        assertEquals(true, result!!.output["branches_started"])
        assertFalse(result.suspend)
    }
}
