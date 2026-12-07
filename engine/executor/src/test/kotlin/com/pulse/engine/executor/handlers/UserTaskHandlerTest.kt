package com.pulse.engine.executor.handlers

import org.junit.jupiter.api.Test
import kotlin.test.*

class UserTaskHandlerTest {
    @Test
    fun `user task returns suspend true`() {
        val handler = UserTaskHandler()
        val context = mutableMapOf<String, Any?>()
        val result = handler.execute(
            mapOf("assignee_role" to "editor", "actions" to listOf("通过", "拒绝")),
            context
        ).block()
        assertTrue(result!!.suspend, "user-task should suspend")
    }

    @Test
    fun `user task sets context with assignee role`() {
        val handler = UserTaskHandler()
        val context = mutableMapOf<String, Any?>()
        handler.execute(mapOf("assignee_role" to "editor"), context).block()
        assertEquals("pending_approval", context["task_status"])
        assertEquals("editor", context["assignee_role"])
    }

    @Test
    fun `node type is user-task`() {
        assertEquals("user-task", UserTaskHandler().nodeType())
    }
}
