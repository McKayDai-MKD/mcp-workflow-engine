package com.pulse.engine.executor

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.Model
import com.anthropic.models.messages.ThinkingConfigAdaptive
import com.anthropic.models.messages.ThinkingConfigParam
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import reactor.core.publisher.Mono

/**
 * LLM backend backed by the Anthropic Messages API. The client is constructed
 * lazily so the engine can start without any API key set; the first actual
 * [complete] call fails fast if the key is missing.
 *
 * The backend is configurable through environment variables so the same client
 * can be pointed at any Anthropic-compatible endpoint (e.g. DeepSeek):
 *
 *  - ANTHROPIC_MODEL      — model name. Defaults to [Model.CLAUDE_OPUS_4_8].
 *  - ANTHROPIC_BASE_URL   — API base URL. Defaults to https://api.anthropic.com.
 *  - ANTHROPIC_API_KEY    — sent as the `x-api-key` header (Claude default).
 *  - ANTHROPIC_AUTH_TOKEN — sent as `Authorization: Bearer <token>`.
 *
 * DeepSeek compatibility (confirmed against DeepSeek API docs, "Using the
 * Anthropic API", https://api-docs.deepseek.com/guides/anthropic_api/):
 *
 *  - Base URL:   https://api.deepseek.com/anthropic
 *  - Model:      `deepseek-chat` (non-thinking) / `deepseek-reasoner` (thinking),
 *                deprecated 2026-07-24 in favour of `deepseek-v4-flash`
 *                (non-thinking) / `deepseek-v4-pro` (thinking).
 *  - Auth:       the Anthropic `x-api-key` header is fully supported, so set
 *                ANTHROPIC_API_KEY=<DeepSeek API key>. The Bearer-token flow
 *                (ANTHROPIC_AUTH_TOKEN) is also accepted. `anthropic-version`
 *                and `anthropic-beta` headers are ignored.
 *
 * To point this client at DeepSeek:
 *
 *   ANTHROPIC_BASE_URL=https://api.deepseek.com/anthropic
 *   ANTHROPIC_API_KEY=<DeepSeek API key>       # or ANTHROPIC_AUTH_TOKEN
 *   ANTHROPIC_MODEL=deepseek-chat              # or deepseek-v4-flash
 */
@Singleton
class AnthropicLLMClient : LLMClient {
    private val logger = LoggerFactory.getLogger(AnthropicLLMClient::class.java)

    @Volatile
    private var client: AnthropicClient? = null

    @Volatile
    private var model: Model? = null

    override fun complete(systemPrompt: String, userPrompt: String): Mono<String> {
        return Mono.fromCallable {
            val builder = MessageCreateParams.builder()
                .model(resolveModel())
                .maxTokens(4096L)
                .system(systemPrompt)
            // thinking 是 Claude 专属参数：指向 DeepSeek 等第三方端点时省略，否则响应里会带 thinking block，
            // 使 SDK content() 提取文本失败（拿到空 → ai_result = "No response from LLM"）。
            if (isClaudeModel()) {
                builder.thinking(ThinkingConfigParam.ofAdaptive(ThinkingConfigAdaptive.builder().build()))
            }
            val params = builder.addUserMessage(userPrompt).build()

            val response = getClient().messages().create(params)
            val text = response.content()
                .mapNotNull { block -> block.text().map { it.text() }.orElse(null) }
                .joinToString("")
            if (text.isBlank()) "No response from LLM" else text
        }
    }

    /** ANTHROPIC_MODEL 未设置时是 Claude 默认（thinking 可用）；设置了则是第三方模型（省略 thinking）。 */
    private fun isClaudeModel(): Boolean {
        return System.getenv("ANTHROPIC_MODEL")?.trim().isNullOrBlank()
    }

    /**
     * Resolve the model name from ANTHROPIC_MODEL, falling back to Claude Opus.
     * Custom (non-Anthropic) names are passed through via [Model.of], which
     * serializes the raw string untouched — required for DeepSeek model names.
     */
    private fun resolveModel(): Model {
        model?.let { return it }
        synchronized(this) {
            model?.let { return it }
            val envModel = System.getenv("ANTHROPIC_MODEL")?.trim()
            val resolved = if (envModel.isNullOrBlank()) {
                Model.CLAUDE_OPUS_4_8
            } else {
                logger.info("Using LLM model from ANTHROPIC_MODEL: {}", envModel)
                Model.of(envModel)
            }
            model = resolved
            return resolved
        }
    }

    private fun getClient(): AnthropicClient {
        client?.let { return it }
        synchronized(this) {
            client?.let { return it }
            val created = buildClient()
            client = created
            return created
        }
    }

    /**
     * Build the HTTP client. We start from [AnthropicOkHttpClient.fromEnv], which
     * already reads ANTHROPIC_BASE_URL / ANTHROPIC_API_KEY / ANTHROPIC_AUTH_TOKEN,
     * then re-apply each explicitly so a custom base URL or Bearer token is
     * honoured for Anthropic-compatible providers such as DeepSeek. With no env
     * overrides this is equivalent to the original `fromEnv()` call.
     */
    private fun buildClient(): AnthropicClient {
        val builder = AnthropicOkHttpClient.builder().fromEnv()

        val baseUrl = System.getenv("ANTHROPIC_BASE_URL")?.trim()?.takeIf { it.isNotEmpty() }
        val apiKey = System.getenv("ANTHROPIC_API_KEY")?.trim()?.takeIf { it.isNotEmpty() }
        val authToken = System.getenv("ANTHROPIC_AUTH_TOKEN")?.trim()?.takeIf { it.isNotEmpty() }

        baseUrl?.let { builder.baseUrl(it) }
        apiKey?.let { builder.apiKey(it) }
        authToken?.let { builder.authToken(it) }

        logger.info(
            "Initializing Anthropic client (baseUrl={}, apiKey={}, authToken={})",
            baseUrl ?: "<default>",
            if (apiKey != null) "set" else "unset",
            if (authToken != null) "set" else "unset"
        )
        return builder.build()
    }
}
