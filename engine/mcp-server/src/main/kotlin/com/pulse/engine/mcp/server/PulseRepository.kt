package com.pulse.engine.mcp.server

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.pulse.engine.client.StrapiApiClient
import java.util.UUID

/**
 * 通过 Strapi content-api 访问 workflows / workflow-instances / node-types。
 * 不再 JDBC 直写库，让 Strapi 的 draftAndPublish / 关系语义保持完整。
 *
 * 对外字段保持 "status"（MCP 工具返回给 agent 的字段），内部映射到 workflow-instance 的
 * execution_status（Strapi 的 status 是系统保留字段，业务状态用 execution_status）。
 */
class PulseRepository(
    private val api: StrapiApiClient
) {
    private val mapper = jacksonObjectMapper()

    fun listWorkflows(filter: String?, category: String?): List<Map<String, Any?>> {
        val root = api.get("/api/workflows?sort=createdAt:desc&pagination[pageSize]=100")
        val data = root.get("data") ?: return emptyList()
        val all = data.map { it.toWorkflowSummary() }
        return all.filter { wf ->
            (filter.isNullOrBlank() || (wf["name"] as? String)?.contains(filter, true) == true ||
                (wf["key"] as? String)?.contains(filter, true) == true) &&
            (category.isNullOrBlank() || wf["category"] == category)
        }
    }

    fun getWorkflow(idOrKey: String): Map<String, Any?>? {
        // 先按 documentId 查
        var data = api.get("/api/workflows/$idOrKey").get("data")
        if (data == null || data.isNull) {
            // 再按 key 查
            data = api.get("/api/workflows?filters[key][\$eq]=$idOrKey").get("data")?.get(0)
        }
        if (data == null || data.isNull) return null
        return data.toWorkflowDetail()
    }

    fun createWorkflow(
        name: String,
        key: String?,
        nodes: List<Map<String, Any?>>,
        edges: List<Map<String, Any?>>,
        triggerConfig: Map<String, Any?>?,
        category: String?,
        description: String?
    ): Map<String, Any?> {
        val generatedKey = key ?: slugify(name)
        val body = mapOf("data" to mapOf(
            "name" to name,
            "key" to generatedKey,
            "category" to (category ?: "custom"),
            "nodes" to nodes,
            "edges" to edges,
            "trigger_config" to (triggerConfig ?: emptyMap<String, Any?>()),
            "description" to (description ?: "")
        ))
        val created = api.post("/api/workflows", body)
        val docId = created.get("data")?.get("documentId")?.asText()
            ?: return mapOf("error" to "create_workflow failed: ${created.toString()}")
        return mapOf("documentId" to docId, "key" to generatedKey, "name" to name)
    }

    fun createInstance(workflowId: String, workflowVersion: Int, input: Map<String, Any?>): Map<String, Any?> {
        val context = mutableMapOf<String, Any?>(
            "trigger_event" to "mcp.trigger",
            "triggered_at" to java.time.Instant.now().toString(),
            "workflow_document_id" to workflowId
        )
        context.putAll(input)
        // 走自定义 endpoint（用 strapi.documents() 处理 workflow_id relation，绕开 content-api 的 relation bug）
        val body = mapOf(
            "workflowId" to workflowId,
            "workflowVersion" to workflowVersion,
            "context" to context
        )
        val created = api.post("/api/workflow-editor/workflow-instances", body)
        val docId = created.get("documentId")?.asText()
            ?: return mapOf("error" to "create_instance failed: ${created.toString()}")
        return mapOf("documentId" to docId, "status" to "created")
    }

    fun getInstance(instanceId: String): Map<String, Any?>? {
        val data = api.get("/api/workflow-instances/$instanceId").get("data") ?: return null
        if (data.isNull) return null
        return data.toInstance()
    }

    fun listInstances(workflowId: String?, status: String?): List<Map<String, Any?>> {
        val parts = mutableListOf<String>()
        workflowId?.takeIf { it.isNotBlank() }?.let { parts.add("filters[workflow_id][\$eq]=$it") }
        status?.takeIf { it.isNotBlank() }?.let { parts.add("filters[execution_status][\$eq]=$it") }
        val qs = if (parts.isEmpty()) "" else "?" + parts.joinToString("&")
        val root = api.get("/api/workflow-instances$qs&sort=createdAt:desc&pagination[pageSize]=100")
        val data = root.get("data") ?: return emptyList()
        return data.map { it.toInstanceSummary() }
    }

    fun listExecutions(instanceId: String): List<Map<String, Any?>> {
        // node-execution 的 instance_id relation 在 content-api 失效，走自定义端点（Query Engine 查 link 表）
        val root = api.get("/api/workflow-editor/instances/$instanceId/executions")
        val data = root.get("data") ?: return emptyList()
        return data.map { it.toExecution() }
    }

    fun listNodeTypes(category: String?): List<Map<String, Any?>> {
        val qs = if (category.isNullOrBlank()) "" else "?filters[category][\$eq]=$category"
        val root = api.get("/api/node-types$qs&pagination[pageSize]=100")
        val data = root.get("data") ?: return emptyList()
        return data.map { nt ->
            mapOf(
                "type" to nt.textOrNull("type"),
                "label" to nt.textOrNull("label"),
                "category" to nt.textOrNull("category"),
                "icon" to nt.textOrNull("icon"),
                "description" to nt.textOrNull("description"),
                "configSchema" to (nt.get("config_schema")?.let { jsonToAny(it) } ?: emptyMap<String, Any?>())
            )
        }
    }

    fun cancelInstance(instanceId: String): Boolean {
        val root = api.put("/api/workflow-instances/$instanceId", mapOf("data" to mapOf("execution_status" to "cancelled")))
        return root.get("data") != null && !root.get("data").isNull
    }

    private fun slugify(name: String): String =
        name.lowercase().trim().replace(Regex("[^a-z0-9]+"), "-").trim('-')

    private fun jsonToAny(node: JsonNode): Any? {
        if (node.isNull) return null
        if (node.isTextual) return node.asText()
        if (node.isNumber) return node.numberValue()
        if (node.isBoolean) return node.asBoolean()
        return mapper.convertValue(node, Any::class.java)
    }

    private fun JsonNode.textOrNull(field: String): String? =
        if (has(field) && !get(field).isNull) get(field).asText() else null

    private fun JsonNode.toWorkflowSummary() = mapOf(
        "documentId" to textOrNull("documentId"),
        "name" to textOrNull("name"),
        "key" to textOrNull("key"),
        "category" to textOrNull("category"),
        "enabled" to (get("enabled")?.asBoolean() ?: true),
        "version" to (get("version")?.asInt() ?: 1),
        "description" to textOrNull("description")
    )

    private fun JsonNode.toWorkflowDetail() = mapOf(
        "documentId" to textOrNull("documentId"),
        "name" to textOrNull("name"),
        "key" to textOrNull("key"),
        "category" to textOrNull("category"),
        "enabled" to (get("enabled")?.asBoolean() ?: true),
        "version" to (get("version")?.asInt() ?: 1),
        "description" to textOrNull("description"),
        "nodes" to (get("nodes")?.let { jsonToAny(it) } ?: emptyList<Any>()),
        "edges" to (get("edges")?.let { jsonToAny(it) } ?: emptyList<Any>()),
        "triggerConfig" to (get("trigger_config")?.let { jsonToAny(it) })
    )

    private fun JsonNode.toInstance() = mapOf(
        "documentId" to textOrNull("documentId"),
        "workflowVersion" to (get("workflow_version")?.asInt() ?: 1),
        "status" to textOrNull("execution_status"),
        "currentNodeIds" to (get("current_node_ids")?.let { jsonToAny(it) } ?: emptyList<Any>()),
        "context" to (get("context")?.let { jsonToAny(it) } ?: emptyMap<String, Any?>()),
        "ownerId" to textOrNull("owner_id"),
        "startedAt" to textOrNull("started_at"),
        "completedAt" to textOrNull("completed_at"),
        "lastHeartbeat" to textOrNull("last_heartbeat"),
        "retryCount" to (get("retry_count")?.asInt() ?: 0),
        "errorLog" to (get("error_log")?.let { jsonToAny(it) } ?: emptyList<Any>())
    )

    private fun JsonNode.toInstanceSummary() = mapOf(
        "documentId" to textOrNull("documentId"),
        "status" to textOrNull("execution_status"),
        "currentNodeIds" to (get("current_node_ids")?.let { jsonToAny(it) } ?: emptyList<Any>()),
        "context" to (get("context")?.let { jsonToAny(it) } ?: emptyMap<String, Any?>()),
        "ownerId" to textOrNull("owner_id"),
        "startedAt" to textOrNull("started_at"),
        "completedAt" to textOrNull("completed_at")
    )

    private fun JsonNode.toExecution() = mapOf(
        "documentId" to textOrNull("documentId"),
        "nodeId" to textOrNull("nodeId"),
        "nodeType" to textOrNull("nodeType"),
        "status" to textOrNull("status"),
        "input" to (get("input")?.let { jsonToAny(it) } ?: emptyMap<String, Any?>()),
        "output" to (get("output")?.let { jsonToAny(it) } ?: emptyMap<String, Any?>()),
        "errorMessage" to textOrNull("errorMessage"),
        "startedAt" to textOrNull("startedAt"),
        "completedAt" to textOrNull("completedAt")
    )
}
