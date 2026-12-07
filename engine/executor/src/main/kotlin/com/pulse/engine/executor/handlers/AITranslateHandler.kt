package com.pulse.engine.executor.handlers

import com.pulse.engine.executor.LLMClient
import jakarta.inject.Singleton
import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import reactor.core.publisher.Mono

@Singleton
class AITranslateHandler(private val llmClient: LLMClient) : NodeHandler {
    override fun nodeType() = "ai-translate"
    override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
        return AIHandlerSupport.execute(
            llmClient, config, context,
            "You are a translation assistant. Translate the provided text to the target language."
        )
    }
}
