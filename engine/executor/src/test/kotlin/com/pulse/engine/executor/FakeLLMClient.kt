package com.pulse.engine.executor

import reactor.core.publisher.Mono

class FakeLLMClient(private val response: String = "fake response") : LLMClient {
    var lastSystemPrompt: String? = null
    var lastUserPrompt: String? = null

    override fun complete(systemPrompt: String, userPrompt: String): Mono<String> {
        lastSystemPrompt = systemPrompt
        lastUserPrompt = userPrompt
        return Mono.just(response)
    }
}
