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

@Singleton
class StrapiEntityHandler : NodeHandler {
    private val logger = org.slf4j.LoggerFactory.getLogger(StrapiEntityHandler::class.java)
    private val mapper = jacksonObjectMapper()
    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build()

    override fun nodeType() = "strapi-entity"

    override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
        val contentType = config["content_type"] as? String ?: return Mono.just(NodeResult.failed("No content_type"))
        val operation = (config["operation"] as? String)?.lowercase() ?: return Mono.just(NodeResult.failed("No operation"))
        val entityId = config["entity_id"] as? String
        @Suppress("UNCHECKED_CAST")
        val fields = config["fields"] as? Map<String, Any?> ?: emptyMap()

        val baseUrl = System.getenv("STRAPI_URL") ?: System.getProperty("strapi.url", "http://localhost:1337")
        val token = System.getenv("STRAPI_TOKEN") ?: System.getProperty("strapi.token", "")

        val resolvedEntityId = entityId?.let { TemplateInterpolator.interpolate(it, context) }
        if (operation in setOf("update", "delete", "publish", "unpublish") && resolvedEntityId == null) {
            return Mono.just(NodeResult.failed("No entity_id for operation: $operation"))
        }

        val resolvedFields = fields.mapValues { (_, v) ->
            if (v is String) TemplateInterpolator.interpolate(v, context) else v
        }

        val request = buildRequest(operation, contentType, resolvedEntityId, resolvedFields)
            ?: return Mono.just(NodeResult.failed("Unsupported operation: $operation"))

        return try {
            val builder = HttpRequest.newBuilder(URI.create("$baseUrl${request.path}"))
                .timeout(Duration.ofSeconds(10))
            if (token.isNotEmpty()) builder.header("Authorization", "Bearer $token")
            when (request.method) {
                "GET" -> builder.GET()
                "DELETE" -> builder.DELETE()
                else -> {
                    builder.header("Content-Type", "application/json")
                    builder.method(request.method, HttpRequest.BodyPublishers.ofString(request.body))
                }
            }

            val response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString())
            val status = response.statusCode()

            if (status in 200..299) {
                val output = mutableMapOf<String, Any?>(
                    "status" to "executed",
                    "content_type" to contentType,
                    "operation" to operation,
                    "status_code" to status
                )
                if (resolvedEntityId != null) output["entity_id"] = resolvedEntityId
                // create 时解析响应体拿到新实体 documentId，供 compensate 撤销
                if (operation == "create") {
                    parseCreatedEntityId(response.body())?.let { output["created_entity_id"] = it }
                }
                context["last_strapi_operation"] = mapOf(
                    "content_type" to contentType,
                    "operation" to operation,
                    "status" to "executed",
                    "executed_at" to java.time.Instant.now().toString()
                )
                Mono.just(NodeResult.success(output = output))
            } else {
                Mono.just(NodeResult.failed("Strapi returned HTTP $status"))
            }
        } catch (e: Exception) {
            Mono.just(NodeResult.failed("Strapi request failed: ${e.message}"))
        }
    }

    private data class StrapiRequest(val method: String, val path: String, val body: String)

    private fun buildRequest(operation: String, contentType: String, entityId: String?, fields: Map<String, Any?>): StrapiRequest? {
        val ctPath = "/api/$contentType"
        return when (operation) {
            "create" -> StrapiRequest("POST", ctPath, mapper.writeValueAsString(mapOf("data" to fields)))
            "update" -> StrapiRequest("PUT", "$ctPath/$entityId", mapper.writeValueAsString(mapOf("data" to fields)))
            "delete" -> StrapiRequest("DELETE", "$ctPath/$entityId", "")
            "publish" -> StrapiRequest("POST", "$ctPath/$entityId/actions/publish", "")
            "unpublish" -> StrapiRequest("POST", "$ctPath/$entityId/actions/unpublish", "")
            else -> null
        }
    }

    override fun compensate(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<Void> {
        val contentType = config["content_type"] as? String ?: return Mono.empty()
        val operation = (config["operation"] as? String)?.lowercase() ?: return Mono.empty()
        // 只补偿 create（delete 撤销刚创建的实体）；update/publish 等不做逆操作
        if (operation != "create") return Mono.empty()
        val entityId = context["created_entity_id"] as? String ?: return Mono.empty()

        val baseUrl = System.getenv("STRAPI_URL") ?: System.getProperty("strapi.url", "http://localhost:1337")
        val token = System.getenv("STRAPI_TOKEN") ?: System.getProperty("strapi.token", "")

        return try {
            val builder = HttpRequest.newBuilder(URI.create("$baseUrl/api/$contentType/$entityId"))
                .timeout(Duration.ofSeconds(10))
                .DELETE()
            if (token.isNotEmpty()) builder.header("Authorization", "Bearer $token")
            val response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() in 200..299) {
                logger.info("Compensated strapi-entity: deleted $contentType/$entityId")
            } else {
                logger.warn("Compensation failed for $contentType/$entityId: HTTP ${response.statusCode()}")
            }
            Mono.empty()
        } catch (e: Exception) {
            logger.warn("Compensation error for $contentType: ${e.message}")
            Mono.empty()
        }
    }

    private fun parseCreatedEntityId(responseBody: String): String? {
        return try {
            val json = mapper.readTree(responseBody)
            json.get("data")?.get("documentId")?.asText()
        } catch (e: Exception) {
            null
        }
    }
}
