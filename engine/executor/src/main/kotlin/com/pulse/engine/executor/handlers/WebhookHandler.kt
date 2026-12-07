package com.pulse.engine.executor.handlers

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import jakarta.inject.Singleton
import reactor.core.publisher.Mono
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant

@Singleton
class WebhookHandler : NodeHandler {
    private val mapper = jacksonObjectMapper()
    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build()

    override fun nodeType() = "webhook"

    override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
        val rawUrl = config["url"] as? String ?: return Mono.just(NodeResult.failed("No URL configured"))
        val method = (config["method"] as? String ?: "POST").uppercase()
        @Suppress("UNCHECKED_CAST")
        val headers = config["headers"] as? Map<String, Any?> ?: emptyMap()
        val bodyTemplate = config["body_template"] as? String
        @Suppress("UNCHECKED_CAST")
        val responseMapping = config["response_mapping"] as? Map<String, Any?> ?: emptyMap()

        val url = TemplateInterpolator.interpolate(rawUrl, context)
        val body = bodyTemplate?.let { TemplateInterpolator.interpolate(it, context) }

        return try {
            val requestBuilder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
            for ((name, value) in headers) {
                requestBuilder.header(name, TemplateInterpolator.interpolate(value?.toString() ?: "", context))
            }
            val bodyPublisher = if (body.isNullOrEmpty()) {
                HttpRequest.BodyPublishers.noBody()
            } else {
                HttpRequest.BodyPublishers.ofString(body)
            }
            when (method) {
                "GET" -> requestBuilder.GET()
                "DELETE" -> requestBuilder.DELETE()
                else -> requestBuilder.method(method, bodyPublisher)
            }

            val response = httpClient.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString())
            val status = response.statusCode()
            val responseBody = response.body()

            if (status in 200..299) {
                val output = mutableMapOf<String, Any?>(
                    "webhook_triggered" to true,
                    "webhook_status" to status,
                    "url" to url,
                    "method" to method
                )
                applyResponseMapping(responseBody, responseMapping, output)
                context["last_webhook"] = mapOf(
                    "url" to url, "method" to method, "status" to status,
                    "executed_at" to Instant.now().toString()
                )
                Mono.just(NodeResult.success(output = output))
            } else {
                Mono.just(NodeResult.failed("Webhook returned HTTP $status"))
            }
        } catch (e: Exception) {
            Mono.just(NodeResult.failed("Webhook request failed: ${e.message}"))
        }
    }

    private fun applyResponseMapping(responseBody: String, mapping: Map<String, Any?>, output: MutableMap<String, Any?>) {
        if (responseBody.isBlank() || mapping.isEmpty()) return
        val json = try {
            mapper.readValue(responseBody, Any::class.java)
        } catch (e: Exception) {
            return
        }
        if (json !is Map<*, *>) return
        @Suppress("UNCHECKED_CAST")
        val jsonMap = json as Map<String, Any?>
        for ((responseField, outputKey) in mapping) {
            val value = jsonMap[responseField] ?: continue
            output[outputKey?.toString() ?: responseField] = value
        }
    }
}
