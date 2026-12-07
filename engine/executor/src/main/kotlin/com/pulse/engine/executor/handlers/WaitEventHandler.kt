package com.pulse.engine.executor.handlers

import jakarta.inject.Singleton
import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import reactor.core.publisher.Mono

@Singleton
class WaitEventHandler : NodeHandler {
    override fun nodeType() = "wait-event"

    override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
        val eventType = config["event_type"] as? String ?: return Mono.just(NodeResult.failed("No event_type"))
        val timeoutSeconds = (config["timeout_seconds"] as? Number)?.toLong()
            ?: return Mono.just(NodeResult.failed("No timeout_seconds"))

        return Mono.just(NodeResult(
            output = mapOf(
                "waiting_for_event" to eventType,
                "wait_timeout_seconds" to timeoutSeconds,
                "wait_started_at" to java.time.Instant.now().toString()
            ),
            suspend = true,
            resumeAfterSeconds = timeoutSeconds,
            resumeInput = mapOf("action" to "timeout", "timeout" to true)
        ))
    }
}
