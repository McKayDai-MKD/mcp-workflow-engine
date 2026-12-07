package com.pulse.engine.executor

import com.pulse.engine.mcp.client.MCPClientManager
import com.pulse.engine.mcp.client.MCPServerConfig
import io.micronaut.context.event.ApplicationEventListener
import io.micronaut.context.event.StartupEvent
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory

/**
 * 启动时把 MCP server 注册到 [MCPClientManager]，供 mcp-tool 节点调用。
 * demo 阶段从环境变量读一个 stdio server（默认 echo-demo）；
 * 未来可改为从 Strapi 的 mcp-server-registry 读取配置。
 */
@Singleton
class McpServerRegistration(
    private val mcpClientManager: MCPClientManager
) : ApplicationEventListener<StartupEvent> {
    private val logger = LoggerFactory.getLogger(McpServerRegistration::class.java)

    override fun onApplicationEvent(event: StartupEvent) {
        val name = System.getenv("PULSE_DEMO_MCP_NAME") ?: "echo-demo"
        val command = System.getenv("PULSE_DEMO_MCP_COMMAND") ?: "python3"
        val args = System.getenv("PULSE_DEMO_MCP_ARGS")
            ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?: listOf("./docs/demo/demo_mcp_server.py")

        mcpClientManager.registerServer(
            MCPServerConfig(name = name, transport = "stdio", command = command, args = args)
        )
        logger.info("Registered MCP server for mcp-tool: $name ($command ${args.joinToString(" ")})")
    }
}
