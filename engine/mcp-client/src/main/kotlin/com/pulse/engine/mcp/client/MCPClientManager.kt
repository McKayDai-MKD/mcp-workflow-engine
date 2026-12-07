package com.pulse.engine.mcp.client

import io.modelcontextprotocol.client.McpSyncClient
import io.modelcontextprotocol.spec.McpSchema
import org.slf4j.LoggerFactory
import reactor.core.publisher.Mono
import java.util.concurrent.ConcurrentHashMap

data class MCPServerConfig(
    val name: String,
    val transport: String, // "stdio" or "http-sse"
    val command: String? = null,
    val args: List<String> = emptyList(),
    val env: Map<String, String> = emptyMap(),
    val url: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val timeoutMs: Long = 30000,
    val allowedTools: List<String> = emptyList()
)

data class MCPTool(
    val name: String,
    val description: String = "",
    val inputSchema: Map<String, Any?> = emptyMap()
)

class MCPClientManager {
    private val logger = LoggerFactory.getLogger(MCPClientManager::class.java)
    private val servers = ConcurrentHashMap<String, MCPServerConfig>()
    private val toolCache = ConcurrentHashMap<String, List<MCPTool>>()
    private val stdioClients = ConcurrentHashMap<String, McpSyncClient>()
    private val clientFactory = McpClientFactory()

    fun registerServer(config: MCPServerConfig) {
        servers[config.name] = config
        logger.info("Registered MCP Server: ${config.name} (${config.transport})")
    }

    fun unregisterServer(name: String) {
        servers.remove(name)
        toolCache.remove(name)
        stdioClients.remove(name)?.let { client ->
            try {
                client.close()
            } catch (e: Exception) {
                logger.warn("Failed to close MCP client $name: ${e.message}")
            }
        }
        logger.info("Unregistered MCP Server: $name")
    }

    fun getRegisteredServers(): List<String> = servers.keys().toList()

    fun getServerConfig(name: String): MCPServerConfig? = servers[name]

    fun listTools(serverName: String): Mono<List<MCPTool>> {
        // Check cache first
        toolCache[serverName]?.let { return Mono.just(it) }

        val config = servers[serverName]
            ?: return Mono.error(IllegalArgumentException("MCP Server not found: $serverName"))

        return when (config.transport) {
            "stdio" -> discoverToolsStdio(config)
            "http-sse" -> discoverToolsHttp(config)
            else -> Mono.error(IllegalArgumentException("Unknown transport: ${config.transport}"))
        }.map { tools ->
            val filtered = if (config.allowedTools.isEmpty()) tools
                else tools.filter { config.allowedTools.contains(it.name) }
            toolCache[serverName] = filtered
            filtered
        }
    }

    fun callTool(serverName: String, toolName: String, arguments: Map<String, Any?>): Mono<Map<String, Any?>> {
        val config = servers[serverName]
            ?: return Mono.error(IllegalArgumentException("MCP Server not found: $serverName"))

        if (config.allowedTools.isNotEmpty() && !config.allowedTools.contains(toolName)) {
            return Mono.error(SecurityException("Tool not in whitelist: $toolName"))
        }

        return when (config.transport) {
            "stdio" -> callToolStdio(config, toolName, arguments)
            "http-sse" -> callToolHttp(config, toolName, arguments)
            else -> Mono.error(IllegalArgumentException("Unknown transport: ${config.transport}"))
        }
    }

    private fun discoverToolsStdio(config: MCPServerConfig): Mono<List<MCPTool>> {
        logger.info("Discovering tools from stdio MCP Server: ${config.name}")
        return Mono.fromCallable {
            val client = getOrCreateStdioClient(config)
            client.listTools().tools().map { tool ->
                MCPTool(
                    name = tool.name(),
                    description = tool.description() ?: "",
                    inputSchema = tool.inputSchema() ?: emptyMap()
                )
            }
        }
    }

    private fun discoverToolsHttp(config: MCPServerConfig): Mono<List<MCPTool>> {
        logger.info("Discovering tools from HTTP-SSE MCP Server: ${config.name}")
        // Placeholder: HTTP-SSE transport pending
        return Mono.just(emptyList())
    }

    private fun callToolStdio(config: MCPServerConfig, toolName: String, arguments: Map<String, Any?>): Mono<Map<String, Any?>> {
        logger.info("Calling tool via stdio: ${config.name}/$toolName")
        return Mono.fromCallable {
            val client = getOrCreateStdioClient(config)
            val result = client.callTool(
                McpSchema.CallToolRequest.builder(toolName)
                    .arguments(arguments)
                    .build()
            )
            extractCallToolResult(result)
        }
    }

    private fun callToolHttp(config: MCPServerConfig, toolName: String, arguments: Map<String, Any?>): Mono<Map<String, Any?>> {
        logger.info("Calling tool via HTTP-SSE: ${config.name}/$toolName")
        return Mono.just(mapOf("status" to "not_implemented", "note" to "HTTP-SSE MCP transport pending"))
    }

    fun refreshTools(serverName: String): Mono<List<MCPTool>> {
        toolCache.remove(serverName)
        return listTools(serverName)
    }

    private fun getOrCreateStdioClient(config: MCPServerConfig): McpSyncClient {
        return stdioClients.computeIfAbsent(config.name) {
            val client = clientFactory.createSyncClient(config)
            client.initialize()
            logger.info("Initialized stdio MCP client: ${config.name}")
            client
        }
    }

    private fun extractCallToolResult(result: McpSchema.CallToolResult): Map<String, Any?> {
        val structured = result.structuredContent()
        if (structured is Map<*, *>) {
            @Suppress("UNCHECKED_CAST")
            return mapOf(
                "content" to (structured as Map<String, Any?>),
                "isError" to (result.isError() ?: false)
            )
        }
        val text = result.content()
            .filterIsInstance<McpSchema.TextContent>()
            .joinToString("\n") { it.text() ?: "" }
        return mapOf(
            "content" to text,
            "isError" to (result.isError() ?: false)
        )
    }
}
