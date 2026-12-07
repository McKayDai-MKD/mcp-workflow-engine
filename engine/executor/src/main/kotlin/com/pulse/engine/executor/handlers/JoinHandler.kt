package com.pulse.engine.executor.handlers

import jakarta.inject.Singleton
import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import reactor.core.publisher.Mono

@Singleton
class JoinHandler : NodeHandler {
    override fun nodeType() = "join"

    override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
        val strategy = config["strategy"] as? String ?: "ALL"
        return Mono.just(NodeResult.success(output = mapOf("strategy" to strategy)))
    }
}
