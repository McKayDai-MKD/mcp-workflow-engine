package com.pulse.engine.executor.handlers

import jakarta.inject.Singleton
import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import reactor.core.publisher.Mono

@Singleton
class StartHandler : NodeHandler {
    override fun nodeType() = "start"
    override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
        return Mono.just(NodeResult.success(output = emptyMap(), next = "default"))
    }
}
