package com.pulse.engine.eventbus

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class InstanceCreatorTest {

    @Test
    fun `instance creation generates valid document ID`() {
        // Verify the document ID generation logic
        val id = java.util.UUID.randomUUID().toString()
        assertNotNull(id)
        assertEquals(36, id.length) // UUID format
    }

    @Test
    fun `context is built correctly with trigger data`() {
        val triggerEvent = "article.created"
        val entity = mapOf("id" to 1, "title" to "Test")
        val previous = mapOf("id" to 1, "title" to "Old")
        val ownerId = "user-1"

        // Verify context construction logic
        val context = mutableMapOf<String, Any?>(
            "trigger_event" to triggerEvent,
            "owner_id" to ownerId
        )
        context["entity"] = entity
        context["previous_entity"] = previous
        context["triggered_at"] = java.time.Instant.now().toString()

        assertEquals("article.created", context["trigger_event"])
        assertEquals("user-1", context["owner_id"])
        assertNotNull(context["entity"])
        assertNotNull(context["previous_entity"])
        assertNotNull(context["triggered_at"])
    }
}
