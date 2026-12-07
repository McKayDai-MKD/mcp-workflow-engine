package com.pulse.engine.eventbus

import com.pulse.engine.model.TriggerConfig
import org.junit.jupiter.api.Test

class EventMatcherTest {

    private val matcher = EventMatcher()

    @Test
    fun `matches exact event type`() {
        val trigger = TriggerConfig(type = "strapi-lifecycle", event = "article.updated")
        assert(matcher.matches(trigger, "article.updated", null, emptyMap()))
    }

    @Test
    fun `does not match different event type`() {
        val trigger = TriggerConfig(type = "strapi-lifecycle", event = "article.updated")
        assert(!matcher.matches(trigger, "article.created", null, emptyMap()))
    }

    @Test
    fun `matches event type and content type`() {
        val trigger = TriggerConfig(type = "strapi-lifecycle", event = "article.updated", contentType = "api::article.article")
        assert(matcher.matches(trigger, "article.updated", "api::article.article", emptyMap()))
    }

    @Test
    fun `does not match wrong content type`() {
        val trigger = TriggerConfig(type = "strapi-lifecycle", event = "article.updated", contentType = "api::article.article")
        assert(!matcher.matches(trigger, "article.updated", "api::page.page", emptyMap()))
    }

    @Test
    fun `matches with conditions`() {
        val trigger = TriggerConfig(
            type = "strapi-lifecycle",
            event = "article.updated",
            conditions = mapOf("status" to "published")
        )
        val payload = mapOf("status" to "published", "title" to "Hello")
        assert(matcher.matches(trigger, "article.updated", null, payload))
    }

    @Test
    fun `does not match when condition values differ`() {
        val trigger = TriggerConfig(
            type = "strapi-lifecycle",
            event = "article.updated",
            conditions = mapOf("status" to "published")
        )
        val payload = mapOf("status" to "draft")
        assert(!matcher.matches(trigger, "article.updated", null, payload))
    }

    @Test
    fun `matches trigger with no event filter`() {
        val trigger = TriggerConfig(type = "webhook")
        assert(matcher.matches(trigger, "any.event", null, emptyMap()))
    }
}
