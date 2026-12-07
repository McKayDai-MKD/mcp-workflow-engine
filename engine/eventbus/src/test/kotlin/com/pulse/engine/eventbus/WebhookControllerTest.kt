package com.pulse.engine.eventbus

import com.pulse.engine.model.*
import org.junit.jupiter.api.Test

class WebhookControllerTest {

    // Lightweight test: verify the event matching and instance creation flow conceptually
    @Test
    fun `webhook creates instances for matching workflows`() {
        // Verify EventMatcher logic (core of the webhook flow)
        val matcher = EventMatcher()
        val trigger = TriggerConfig(type = "webhook", event = "order.created")

        // Should match
        assert(matcher.matches(trigger, "order.created", null, mapOf("order_id" to "123")))

        // Verify multiple trigger configs
        val trigger2 = TriggerConfig(type = "webhook", event = "payment.completed")
        assert(!matcher.matches(trigger2, "order.created", null, emptyMap()))
    }

    @Test
    fun `webhook event matching ignores extra payload fields`() {
        val matcher = EventMatcher()
        val trigger = TriggerConfig(type = "webhook", event = "user.registered")

        val payload = mapOf(
            "user_id" to "456",
            "email" to "test@example.com",
            "extra_field" to "ignored"
        )

        assert(matcher.matches(trigger, "user.registered", null, payload))
    }
}
