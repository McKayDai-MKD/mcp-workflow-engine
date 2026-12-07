package com.pulse.engine.executor.handlers

import org.junit.jupiter.api.Test
import kotlin.test.*

class ConditionHandlerTest {
    @Test
    fun `condition evaluates to true branch when expression matches`() {
        val handler = ConditionHandler()
        val context = mutableMapOf<String, Any?>("score" to 85)
        val result = handler.execute(mapOf("expression" to "score > 80"), context).block()
        assertEquals("true", result!!.next)
        assertEquals(true, result.output["result"])
    }

    @Test
    fun `condition evaluates to false branch when expression fails`() {
        val handler = ConditionHandler()
        val context = mutableMapOf<String, Any?>("score" to 50)
        val result = handler.execute(mapOf("expression" to "score > 80"), context).block()
        assertEquals("false", result!!.next)
        assertEquals(false, result.output["result"])
    }

    @Test
    fun `condition with == operator`() {
        val handler = ConditionHandler()
        val context = mutableMapOf<String, Any?>("status" to "approved")
        val result = handler.execute(mapOf("expression" to "status == approved"), context).block()
        assertEquals("true", result!!.next)
    }

    @Test
    fun `condition with missing expression returns failed`() {
        val handler = ConditionHandler()
        val result = handler.execute(emptyMap(), mutableMapOf()).block()
        assertNotNull(result!!.error)
    }

    @Test
    fun `node type is condition`() {
        assertEquals("condition", ConditionHandler().nodeType())
    }
}
