package com.pulse.engine.executor.handlers

import com.pulse.engine.executor.LLMClient
import com.pulse.engine.model.NodeResult
import reactor.core.publisher.Mono

/**
 * Shared prompt-building + LLM invocation for the AI node family. Each AI
 * node reads `system_prompt` / `user_prompt_template` from its config,
 * interpolates `{{key}}` placeholders against the instance context, and
 * stores the model's response back into `context["ai_result"]`.
 */
object AIHandlerSupport {
    fun execute(
        llmClient: LLMClient,
        config: Map<String, Any?>,
        context: MutableMap<String, Any?>,
        defaultSystemPrompt: String
    ): Mono<NodeResult> {
        val systemPrompt = config["system_prompt"] as? String ?: defaultSystemPrompt
        val template = config["user_prompt_template"] as? String ?: ""
        val userPrompt = TemplateInterpolator.interpolate(template, context).ifBlank { context.toString() }

        return llmClient.complete(systemPrompt, userPrompt).map { result ->
            context["ai_result"] = result
            NodeResult.success(output = mapOf("ai_status" to "executed", "ai_result" to result))
        }
    }
}
