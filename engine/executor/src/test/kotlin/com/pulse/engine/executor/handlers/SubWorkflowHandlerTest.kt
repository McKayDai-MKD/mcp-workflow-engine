package com.pulse.engine.executor.handlers

import org.junit.jupiter.api.Test
import kotlin.test.*

class SubWorkflowHandlerTest {
    @Test
    fun `sub workflow suspends with sub workflow key`() {
        val handler = SubWorkflowHandler()
        val result = handler.execute(
            mapOf("workflow_key" to "child_approval"),
            mutableMapOf()
        ).block()

        assertNotNull(result)
        assertTrue(result!!.suspend, "sub-workflow should suspend parent")
        assertEquals("child_approval", result.subWorkflowKey)
        assertEquals("child_approval", result.output["sub_workflow_key"])
    }

    @Test
    fun `sub workflow without key returns failed`() {
        val handler = SubWorkflowHandler()
        val result = handler.execute(emptyMap(), mutableMapOf()).block()
        assertNotNull(result!!.error)
    }

    @Test
    fun `node type is sub-workflow`() {
        assertEquals("sub-workflow", SubWorkflowHandler().nodeType())
    }
}
