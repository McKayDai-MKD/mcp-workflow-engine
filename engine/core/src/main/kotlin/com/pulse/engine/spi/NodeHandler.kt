package com.pulse.engine.spi

import com.pulse.engine.model.NodeResult
import reactor.core.publisher.Mono

interface NodeHandler {
    fun nodeType(): String

    fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult>

    fun compensate(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<Void> {
        return Mono.empty()
    }
}
