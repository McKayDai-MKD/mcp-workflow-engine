package com.pulse.engine.executor.handlers

import com.pulse.engine.executor.LLMClient
import jakarta.inject.Singleton
import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import reactor.core.publisher.Mono

@Singleton
class AIClassifyHandler(private val llmClient: LLMClient) : NodeHandler {
    override fun nodeType() = "ai-classify"
    override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
        return AIHandlerSupport.execute(
            llmClient, config, context,
            "You are a classification assistant. Respond with only the classification label."
        )
    }
}
