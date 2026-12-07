package com.pulse.engine.executor.handlers

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.*

class WebhookHandlerTest {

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
    fun `webhook sends POST with interpolated body and headers and maps response`() {
        val captured = ConcurrentHashMap<String, String>()

        withServer({ exchange ->
            captured["method"] = exchange.requestMethod
            captured["header"] = exchange.requestHeaders.getFirst("X-Custom") ?: ""
            captured["body"] = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            val resp = """{"id":"42","status":"ok"}""".toByteArray()
            exchange.sendResponseHeaders(200, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }) { port ->
            val handler = WebhookHandler()
            val context = mutableMapOf<String, Any?>("name" to "Alice")
            val result = handler.execute(mapOf(
                "url" to "http://localhost:$port/",
                "method" to "POST",
                "headers" to mapOf("X-Custom" to "val-{{name}}"),
                "body_template" to """{"hello":"{{name}}"}""",
                "response_mapping" to mapOf("id" to "created_id", "status" to "status")
            ), context).block()

            assertNotNull(result)
            assertFalse(result!!.suspend)
            assertEquals(true, result.output["webhook_triggered"])
            assertEquals(200, result.output["webhook_status"])
            assertEquals("42", result.output["created_id"])
            assertEquals("ok", result.output["status"])
            assertEquals("POST", captured["method"])
            assertEquals("val-Alice", captured["header"])
            assertEquals("""{"hello":"Alice"}""", captured["body"])
            assertNotNull(context["last_webhook"])
        }
    }

    @Test
    fun `webhook returns failed on non-2xx response`() {
        withServer({ exchange ->
            val resp = "internal error".toByteArray()
            exchange.sendResponseHeaders(500, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }) { port ->
            val handler = WebhookHandler()
            val result = handler.execute(mapOf(
                "url" to "http://localhost:$port/",
                "method" to "GET"
            ), mutableMapOf()).block()

            assertNotNull(result)
            assertNotNull(result!!.error)
            assertTrue(result.error!!.contains("500"))
        }
    }

    @Test
    fun `webhook without URL fails`() {
        val handler = WebhookHandler()
        val result = handler.execute(emptyMap(), mutableMapOf()).block()
        assertNotNull(result!!.error)
    }
}
