package com.pulse.engine.mcp.server

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.pulse.engine.client.StrapiApiClient
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapperSupplier
import io.modelcontextprotocol.server.McpServer
import io.modelcontextprotocol.server.McpSyncServerExchange
import io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider
import io.modelcontextprotocol.spec.McpSchema
import org.eclipse.jetty.ee10.servlet.ServletContextHandler
import org.eclipse.jetty.ee10.servlet.ServletHolder
import org.eclipse.jetty.server.Server
import org.slf4j.LoggerFactory

fun main() {
    val logger = LoggerFactory.getLogger("pulse.mcp.server")

    val strapiUrl = System.getenv("STRAPI_URL") ?: "http://127.0.0.1:1337"
    val strapiToken = System.getenv("STRAPI_TOKEN") ?: ""
    val rabbitmqUri = System.getenv("RABBITMQ_URI") ?: "amqp://pulse:pulse_dev@localhost:5672"
    val port = (System.getenv("MCP_PORT") ?: "8091").toInt()

    val api = StrapiApiClient(strapiUrl, strapiToken)
    val repository = PulseRepository(api)
    val trigger = PulseTrigger(rabbitmqUri, repository)
    val mapper = jacksonObjectMapper()

    fun tool(name: String, description: String, inputSchema: Map<String, Any?>): McpSchema.Tool =
        McpSchema.Tool.builder(name, inputSchema)
            .description(description)
            .build()

    fun textResult(obj: Any?): McpSchema.CallToolResult =
        McpSchema.CallToolResult.builder()
            .content(listOf(McpSchema.TextContent.builder(mapper.writeValueAsString(obj)).build()))
            .build()

    fun errorResult(message: String): McpSchema.CallToolResult =
        McpSchema.CallToolResult.builder()
            .content(listOf(McpSchema.TextContent.builder(message).build()))
            .isError(true)
            .build()

    val transport = HttpServletStreamableServerTransportProvider.builder()
        .jsonMapper(JacksonMcpJsonMapperSupplier().get())
        .mcpEndpoint("/mcp")
        .build()

    val server = McpServer.sync(transport)
        .serverInfo("pulse-workflow-mcp", "1.0.0")
        .instructions(
            "Pulse is a Strapi-native workflow engine. Use these tools to discover node types, " +
                "compose workflows, trigger them and observe execution status. " +
                "Prefer business-language nodes (审核/发布/翻译/通知) over generic ones."
        )
        .strictToolNameValidation(false)
        .toolCall(
            tool("list_workflows", "List published workflow definitions", mapOf(
                "type" to "object",
                "properties" to mapOf(
                    "filter" to mapOf("type" to "string", "description" to "Name/key substring filter"),
                    "category" to mapOf("type" to "string", "description" to "Category filter")
                )
            ))
        ) { _: McpSyncServerExchange, req: McpSchema.CallToolRequest ->
            val args = req.arguments() ?: emptyMap()
            val filter = args["filter"] as? String
            val category = args["category"] as? String
            textResult(mapOf("workflows" to repository.listWorkflows(filter, category)))
        }
        .toolCall(
            tool("get_workflow", "Get a workflow definition by key or documentId", mapOf(
                "type" to "object",
                "properties" to mapOf("idOrKey" to mapOf("type" to "string", "description" to "Workflow key or documentId")),
                "required" to listOf("idOrKey")
            ))
        ) { _: McpSyncServerExchange, req: McpSchema.CallToolRequest ->
            val idOrKey = (req.arguments()?.get("idOrKey")) as? String ?: return@toolCall errorResult("idOrKey is required")
            val wf = repository.getWorkflow(idOrKey) ?: return@toolCall errorResult("Workflow not found: $idOrKey")
            textResult(mapOf("workflow" to wf))
        }
        .toolCall(
            tool("create_workflow", "Compose and persist a new workflow (nodes + edges). It becomes visible in Strapi.", mapOf(
                "type" to "object",
                "properties" to mapOf(
                    "name" to mapOf("type" to "string", "description" to "Human-readable name"),
                    "key" to mapOf("type" to "string", "description" to "Unique slug (auto-generated from name if omitted)"),
                    "nodes" to mapOf("type" to "array", "description" to "Node list: {id,type,label,config}"),
                    "edges" to mapOf("type" to "array", "description" to "Edge list: {id,source,target,label?,condition?}"),
                    "triggerConfig" to mapOf("type" to "object", "description" to "Optional trigger config (event/webhook/cron)"),
                    "category" to mapOf("type" to "string"),
                    "description" to mapOf("type" to "string")
                ),
                "required" to listOf("name", "nodes", "edges")
            ))
        ) { _: McpSyncServerExchange, req: McpSchema.CallToolRequest ->
            val args = req.arguments() ?: emptyMap()
            val name = args["name"] as? String ?: return@toolCall errorResult("name is required")
            @Suppress("UNCHECKED_CAST")
            val nodes = args["nodes"] as? List<Map<String, Any?>> ?: return@toolCall errorResult("nodes is required")
            @Suppress("UNCHECKED_CAST")
            val edges = args["edges"] as? List<Map<String, Any?>> ?: return@toolCall errorResult("edges is required")
            @Suppress("UNCHECKED_CAST")
            val triggerConfig = args["triggerConfig"] as? Map<String, Any?>
            val created = repository.createWorkflow(
                name, args["key"] as? String, nodes, edges, triggerConfig,
                args["category"] as? String, args["description"] as? String
            )
            textResult(mapOf("created" to created))
        }
        .toolCall(
            tool("trigger_workflow", "Trigger a workflow execution by key, with optional input context", mapOf(
                "type" to "object",
                "properties" to mapOf(
                    "workflowKey" to mapOf("type" to "string", "description" to "Workflow key or documentId"),
                    "input" to mapOf("type" to "object", "description" to "Initial input merged into instance context")
                ),
                "required" to listOf("workflowKey")
            ))
        ) { _: McpSyncServerExchange, req: McpSchema.CallToolRequest ->
            val args = req.arguments() ?: emptyMap()
            val key = args["workflowKey"] as? String ?: return@toolCall errorResult("workflowKey is required")
            @Suppress("UNCHECKED_CAST")
            val input = args["input"] as? Map<String, Any?> ?: emptyMap()
            textResult(trigger.triggerWorkflow(key, input))
        }
        .toolCall(
            tool("get_instance", "Get workflow instance status", mapOf(
                "type" to "object",
                "properties" to mapOf("instanceId" to mapOf("type" to "string")),
                "required" to listOf("instanceId")
            ))
        ) { _: McpSyncServerExchange, req: McpSchema.CallToolRequest ->
            val id = req.arguments()?.get("instanceId") as? String ?: return@toolCall errorResult("instanceId is required")
            val inst = repository.getInstance(id) ?: return@toolCall errorResult("Instance not found: $id")
            textResult(mapOf("instance" to inst))
        }
        .toolCall(
            tool("list_instances", "List workflow instances (optionally filtered by workflow or status)", mapOf(
                "type" to "object",
                "properties" to mapOf(
                    "workflowId" to mapOf("type" to "string"),
                    "status" to mapOf("type" to "string", "enum" to listOf("created", "running", "suspended", "completed", "failed", "cancelled"))
                )
            ))
        ) { _: McpSyncServerExchange, req: McpSchema.CallToolRequest ->
            val args = req.arguments() ?: emptyMap()
            textResult(mapOf("instances" to repository.listInstances(args["workflowId"] as? String, args["status"] as? String)))
        }
        .toolCall(
            tool("list_executions", "List node executions for an instance (execution progress/status)", mapOf(
                "type" to "object",
                "properties" to mapOf("instanceId" to mapOf("type" to "string")),
                "required" to listOf("instanceId")
            ))
        ) { _: McpSyncServerExchange, req: McpSchema.CallToolRequest ->
            val id = req.arguments()?.get("instanceId") as? String ?: return@toolCall errorResult("instanceId is required")
            textResult(mapOf("executions" to repository.listExecutions(id)))
        }
        .toolCall(
            tool("cancel_instance", "Cancel a running instance", mapOf(
                "type" to "object",
                "properties" to mapOf("instanceId" to mapOf("type" to "string")),
                "required" to listOf("instanceId")
            ))
        ) { _: McpSyncServerExchange, req: McpSchema.CallToolRequest ->
            val id = req.arguments()?.get("instanceId") as? String ?: return@toolCall errorResult("instanceId is required")
            textResult(mapOf("cancelled" to repository.cancelInstance(id)))
        }
        .toolCall(
            tool("resume_instance", "Resume a suspended instance (e.g. after human approval)", mapOf(
                "type" to "object",
                "properties" to mapOf(
                    "instanceId" to mapOf("type" to "string"),
                    "input" to mapOf("type" to "object")
                ),
                "required" to listOf("instanceId")
            ))
        ) { _: McpSyncServerExchange, req: McpSchema.CallToolRequest ->
            val args = req.arguments() ?: emptyMap()
            val id = args["instanceId"] as? String ?: return@toolCall errorResult("instanceId is required")
            @Suppress("UNCHECKED_CAST")
            val input = args["input"] as? Map<String, Any?> ?: emptyMap()
            textResult(trigger.resumeInstance(id, input))
        }
        .toolCall(
            tool("list_node_types", "List available node types and their config schemas (for composing workflows)", mapOf(
                "type" to "object",
                "properties" to mapOf("category" to mapOf("type" to "string"))
            ))
        ) { _: McpSyncServerExchange, req: McpSchema.CallToolRequest ->
            textResult(mapOf("nodeTypes" to repository.listNodeTypes(req.arguments()?.get("category") as? String)))
        }
        .build()

    logger.info("Pulse MCP server starting on port $port (Streamable HTTP at /mcp)")

    val jetty = Server(port)
    val context = ServletContextHandler()
    context.contextPath = "/"
    jetty.handler = context
    context.addServlet(ServletHolder(transport), "/mcp")
    jetty.start()
    logger.info("Pulse MCP server ready at http://localhost:$port/mcp")
    jetty.join()
}
