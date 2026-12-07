package com.pulse.engine.executor.handlers

import com.pulse.engine.mcp.client.MCPClientManager
import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import jakarta.inject.Singleton
import reactor.core.publisher.Mono

/**
 * 调用外部 MCP server 的工具。config 需 `mcp_server`（已注册名）+ `tool`（工具名）+ `arguments`（参数映射）。
 * arguments 里的字符串值支持 `{{key}}` 插值 instance context。
 */
@Singleton
class MCPToolHandler(private val mcpClientManager: MCPClientManager) : NodeHandler {
    override fun nodeType() = "mcp-tool"

    override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
        val serverName = config["mcp_server"] as? String
            ?: return Mono.just(NodeResult.failed("No mcp_server configured"))
        val toolName = config["tool"] as? String
            ?: return Mono.just(NodeResult.failed("No tool configured"))
        @Suppress("UNCHECKED_CAST")
        val arguments = (config["arguments"] as? Map<String, Any?>) ?: emptyMap()

        val resolvedArgs = arguments.mapValues { (_, v) ->
            if (v is String) TemplateInterpolator.interpolate(v, context) else v
        }

        return mcpClientManager.callTool(serverName, toolName, resolvedArgs)
            .map { result ->
                context["mcp_tool_result"] = result
                NodeResult.success(
                    output = mapOf(
                        "mcp_status" to "executed",
                        "mcp_server" to serverName,
                        "tool" to toolName,
                        "mcp_tool_result" to result
                    )
                )
            }
            .onErrorResume { e ->
                Mono.just(NodeResult.failed("MCP tool call failed: ${e.message}"))
            }
    }
}
