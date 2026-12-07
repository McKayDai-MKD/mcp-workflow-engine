package com.pulse.engine.executor.handlers

import jakarta.inject.Singleton
import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import reactor.core.publisher.Mono

@Singleton
class TimerHandler : NodeHandler {
    override fun nodeType() = "timer"

    override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
        val delaySeconds = (config["delay_seconds"] as? Number)?.toLong()
            ?: return Mono.just(NodeResult.failed("No delay_seconds configured"))

        return Mono.just(NodeResult(
            output = mapOf("timer_delay_seconds" to delaySeconds),
            suspend = true,
            resumeAfterSeconds = delaySeconds
        ))
    }
}
