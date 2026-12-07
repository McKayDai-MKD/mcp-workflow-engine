package com.pulse.engine.executor.handlers

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.*

class StrapiEntityHandlerTest {

    private fun withServer(handler: (HttpExchange) -> Unit, block: (Int) -> Unit) {
        val server = HttpServer.create(InetSocketAddress(0), 0)
        server.createContext("/") { handler(it) }
        server.start()
        try {
            block(server.address.port)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `strapi entity create sends POST with interpolated body`() {
        val captured = ConcurrentHashMap<String, String>()
        withServer({ exchange ->
            captured["method"] = exchange.requestMethod
            captured["path"] = exchange.requestURI.path
            captured["body"] = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            val resp = """{"data":{"documentId":"doc-1"}}""".toByteArray()
            exchange.sendResponseHeaders(200, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }) { port ->
            System.setProperty("strapi.url", "http://localhost:$port")
            val handler = StrapiEntityHandler()
            val result = handler.execute(mapOf(
                "content_type" to "articles",
                "operation" to "create",
                "fields" to mapOf("title" to "Hello {{name}}")
            ), mutableMapOf("name" to "Alice")).block()

            assertNotNull(result)
            assertEquals("executed", result!!.output["status"])
            assertEquals(200, result.output["status_code"])
            assertEquals("POST", captured["method"])
            assertEquals("/api/articles", captured["path"])
            assertTrue(captured["body"]!!.contains("Hello Alice"))
        }
    }

    @Test
    fun `strapi entity update sends PUT to entity id`() {
        val captured = ConcurrentHashMap<String, String>()
        withServer({ exchange ->
            captured["method"] = exchange.requestMethod
            captured["path"] = exchange.requestURI.path
            val resp = """{"data":{"documentId":"42"}}""".toByteArray()
            exchange.sendResponseHeaders(200, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }) { port ->
            System.setProperty("strapi.url", "http://localhost:$port")
            val handler = StrapiEntityHandler()
            val result = handler.execute(mapOf(
                "content_type" to "articles",
                "operation" to "update",
                "entity_id" to "{{article_id}}",
                "fields" to mapOf("status" to "published")
            ), mutableMapOf("article_id" to "42")).block()

            assertNotNull(result)
            assertEquals("PUT", captured["method"])
            assertEquals("/api/articles/42", captured["path"])
        }
    }

    @Test
    fun `strapi entity returns failed on non-2xx`() {
        withServer({ exchange ->
            val resp = "not found".toByteArray()
            exchange.sendResponseHeaders(404, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }) { port ->
            System.setProperty("strapi.url", "http://localhost:$port")
            val handler = StrapiEntityHandler()
            val result = handler.execute(mapOf(
                "content_type" to "articles",
                "operation" to "delete",
                "entity_id" to "999"
            ), mutableMapOf()).block()

            assertNotNull(result)
            assertNotNull(result!!.error)
            assertTrue(result.error!!.contains("404"))
        }
    }

    @Test
    fun `strapi entity without content_type fails`() {
        val handler = StrapiEntityHandler()
        val result = handler.execute(emptyMap(), mutableMapOf()).block()
        assertNotNull(result!!.error)
    }

    @Test
    fun `strapi entity without operation fails`() {
        val handler = StrapiEntityHandler()
        val result = handler.execute(
            mapOf("content_type" to "articles"),
            mutableMapOf()
        ).block()
        assertNotNull(result!!.error)
    }
}
