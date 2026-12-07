package com.pulse.engine.mcp.client

import io.modelcontextprotocol.client.McpClient
import io.modelcontextprotocol.client.McpSyncClient
import io.modelcontextprotocol.client.transport.ServerParameters
import io.modelcontextprotocol.client.transport.StdioClientTransport
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapperSupplier
import io.modelcontextprotocol.spec.McpSchema
import java.time.Duration

/**
 * Builds [McpSyncClient] instances for stdio MCP servers. Each client spawns the
 * configured subprocess and communicates over stdin/stdout (JSON-RPC).
 */
class McpClientFactory {
    fun createSyncClient(config: MCPServerConfig): McpSyncClient {
        val command = config.command
            ?: throw IllegalArgumentException("stdio server '${config.name}' requires a command")

        val params = ServerParameters.builder(command)
            .args(config.args)
            .env(config.env)
            .build()

        val transport = StdioClientTransport(params, JacksonMcpJsonMapperSupplier().get())

        return McpClient.sync(transport)
            .clientInfo(McpSchema.Implementation.builder("pulse-engine", "1.0.0").build())
            .requestTimeout(Duration.ofMillis(config.timeoutMs))
            .build()
    }
}
