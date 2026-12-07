package com.pulse.engine.eventbus

import com.pulse.engine.model.TriggerConfig
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory

@Singleton
class EventMatcher {
    private val logger = LoggerFactory.getLogger(EventMatcher::class.java)

    fun matches(trigger: TriggerConfig, eventType: String, contentType: String?, payload: Map<String, Any?>): Boolean {
        // Check event type match
        if (trigger.event != null && trigger.event != eventType) {
            return false
        }

        // Check content type match
        if (trigger.contentType != null && contentType != null && trigger.contentType != contentType) {
            return false
        }

        // Check conditions if present
        val conditions = trigger.conditions
        if (conditions != null && conditions.isNotEmpty()) {
            return evaluateConditions(conditions, payload)
        }

        return true
    }

    private fun evaluateConditions(conditions: Map<String, Any?>, payload: Map<String, Any?>): Boolean {
        for ((key, expectedValue) in conditions) {
            val actualValue = getNestedValue(payload, key)
            if (actualValue != expectedValue) {
                logger.debug("Condition not met: $key -> expected=$expectedValue actual=$actualValue")
                return false
            }
        }
        return true
    }

    private fun getNestedValue(map: Map<String, Any?>, path: String): Any? {
        val parts = path.split(".")
        var current: Any? = map
        for (part in parts) {
            if (current is Map<*, *>) {
                @Suppress("UNCHECKED_CAST")
                current = (current as Map<String, Any?>)[part]
            } else {
                return null
            }
        }
        return current
    }
}
