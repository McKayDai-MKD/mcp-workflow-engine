package com.pulse.engine.executor.handlers

import org.junit.jupiter.api.Test
import kotlin.test.*

class NotificationHandlerTest {
    @Test
    fun `notification sends via configured channel`() {
        val handler = NotificationHandler()
        val context = mutableMapOf<String, Any?>("name" to "Alice")
        val result = handler.execute(
            mapOf("channel" to "email", "template" to "Hello {{name}}"),
            context
        ).block()

        assertNotNull(result)
        assertFalse(result!!.suspend)
        assertEquals(true, result.output["notification_sent"])
        assertEquals("email", result.output["channel"])
        assertEquals("Hello Alice", result.output["message"])
        assertNotNull(context["last_notification"])
    }

    @Test
    fun `notification interpolates recipients`() {
        val handler = NotificationHandler()
        val context = mutableMapOf<String, Any?>("name" to "Alice")
        val result = handler.execute(
            mapOf("channel" to "in-app", "template" to "Hi", "recipients" to listOf("{{name}}@example.com")),
            context
        ).block()

        assertNotNull(result)
        assertEquals(listOf("Alice@example.com"), result!!.output["recipients"])
    }

    @Test
    fun `notification defaults to in-app channel`() {
        val handler = NotificationHandler()
        val result = handler.execute(emptyMap(), mutableMapOf()).block()

        assertNotNull(result)
        assertEquals("in-app", result!!.output["channel"])
    }
}
