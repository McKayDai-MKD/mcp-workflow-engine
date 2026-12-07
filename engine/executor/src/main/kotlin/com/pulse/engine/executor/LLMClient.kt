package com.pulse.engine.executor

import reactor.core.publisher.Mono

/**
 * Abstraction over an LLM backend. AI nodes call [complete] with a system
 * prompt and a user prompt and receive the model's text response.
 */
interface LLMClient {
    fun complete(systemPrompt: String, userPrompt: String): Mono<String>
}
