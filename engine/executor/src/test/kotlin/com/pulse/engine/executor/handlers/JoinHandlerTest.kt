package com.pulse.engine.executor.handlers

import org.junit.jupiter.api.Test
import kotlin.test.*

class JoinHandlerTest {
    @Test
    fun `join returns strategy in output`() {
        val handler = JoinHandler()
        val result = handler.execute(mapOf("strategy" to "ANY"), mutableMapOf()).block()
        assertEquals("ANY", result!!.output["strategy"])
        assertFalse(result.suspend)
    }

    @Test
    fun `join defaults to ALL strategy`() {
        val handler = JoinHandler()
        val result = handler.execute(emptyMap(), mutableMapOf()).block()
        assertEquals("ALL", result!!.output["strategy"])
        assertFalse(result.suspend)
    }

    @Test
    fun `node type is join`() {
        assertEquals("join", JoinHandler().nodeType())
    }
}
