package com.pulse.engine.mcp.client

import org.junit.jupiter.api.Test
import java.nio.file.Paths
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MCPClientManagerStdioTest {

    private fun fakeServerPath(): String {
        val url = javaClass.getResource("/fake_mcp_server.py")
            ?: throw IllegalStateException("fake_mcp_server.py not found on test classpath")
        return Paths.get(url.toURI()).toString()
    }

    private fun registerFakeServer(manager: MCPClientManager) {
        manager.registerServer(
            MCPServerConfig(
                name = "fake",
                transport = "stdio",
                command = "python3",
                args = listOf(fakeServerPath()),
                timeoutMs = 10000
            )
        )
    }

    @Test
    fun `listTools discovers tools from stdio server`() {
        val manager = MCPClientManager()
        registerFakeServer(manager)

        try {
            val tools = manager.listTools("fake").block()
            assertNotNull(tools)
            assertEquals(2, tools.size)
            assertEquals("echo", tools[0].name)
            assertEquals("add", tools[1].name)
        } finally {
            manager.unregisterServer("fake")
        }
    }

    @Test
    fun `callTool returns text content from stdio server`() {
        val manager = MCPClientManager()
        registerFakeServer(manager)

        try {
            val result = manager.callTool("fake", "echo", mapOf("message" to "hello")).block()
            assertNotNull(result)
            val content = result["content"] as? String
            assertNotNull(content)
            assertTrue(content.contains("echo"), "expected content to mention tool name, got: $content")
            assertEquals(false, result["isError"])
        } finally {
            manager.unregisterServer("fake")
        }
    }
}
