package com.pulse.engine.client

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * 调 Strapi content-api 的 HTTP 客户端。引擎/MCP 不再直写库，改走 Strapi API，
 * 让 Strapi 的 draftAndPublish / 关系语义保持完整。
 */
class StrapiApiClient(
    private val baseUrl: String,
    private val token: String = ""
) {
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
    private val mapper = jacksonObjectMapper()
    private val logger = org.slf4j.LoggerFactory.getLogger(StrapiApiClient::class.java)

    fun get(path: String): JsonNode =
        http.send(request(path).GET().build(), HttpResponse.BodyHandlers.ofString()).let {
            if (it.statusCode() >= 300) logger.warn("Strapi GET {} -> HTTP {} {}", baseUrl + path, it.statusCode(), it.body().take(200))
            mapper.readTree(it.body())
        }

    fun post(path: String, body: Map<String, Any?>): JsonNode =
        http.send(
            request(path).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build(),
            HttpResponse.BodyHandlers.ofString()
        ).let {
            if (it.statusCode() >= 300) logger.warn("Strapi POST {} -> HTTP {} {}", baseUrl + path, it.statusCode(), it.body().take(200))
            mapper.readTree(it.body())
        }

    fun put(path: String, body: Map<String, Any?>): JsonNode =
        http.send(
            request(path).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build(),
            HttpResponse.BodyHandlers.ofString()
        ).let {
            if (it.statusCode() >= 300) logger.warn("Strapi PUT {} -> HTTP {} {}", baseUrl + path, it.statusCode(), it.body().take(200))
            mapper.readTree(it.body())
        }

    fun delete(path: String): JsonNode =
        http.send(request(path).DELETE().build(), HttpResponse.BodyHandlers.ofString()).let {
            if (it.statusCode() >= 300) logger.warn("Strapi DELETE {} -> HTTP {} {}", baseUrl + path, it.statusCode(), it.body().take(200))
            mapper.readTree(it.body())
        }

    private fun request(path: String): HttpRequest.Builder {
        val b = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(10))
        if (token.isNotEmpty()) b.header("Authorization", "Bearer $token")
        return b
    }
}
