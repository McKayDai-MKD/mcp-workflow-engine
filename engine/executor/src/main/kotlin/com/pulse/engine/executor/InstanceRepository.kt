package com.pulse.engine.executor

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.pulse.engine.client.StrapiApiClient
import com.pulse.engine.model.*
import jakarta.inject.Singleton
import reactor.core.publisher.Mono
import java.time.Instant

@Singleton
class InstanceRepository(private val strapiApiClient: StrapiApiClient) {
    private val mapper = jacksonObjectMapper()

    fun createInstance(
        workflowDocumentId: String,
        workflowVersion: Int,
        context: Map<String, Any?>
    ): Mono<String> = Mono.fromCallable {
        val body = mapOf(
            "workflowId" to workflowDocumentId,
            "workflowVersion" to workflowVersion,
            "context" to context
        )
        val root = strapiApiClient.post("/api/workflow-editor/workflow-instances", body)
        root.get("documentId")?.asText()
            ?: throw IllegalStateException("create instance failed: $root")
    }

    fun findById(documentId: String): Mono<WorkflowInstance?> = Mono.fromCallable {
        val data = strapiApiClient.get("/api/workflow-instances/$documentId").get("data")
        if (data == null || data.isNull) null else data.toInstance(mapper)
    }

    fun updateStatus(documentId: String, status: InstanceStatus): Mono<Void> = Mono.fromCallable {
        val data = mutableMapOf<String, Any?>("execution_status" to status.name.lowercase())
        if (status in listOf(InstanceStatus.COMPLETED, InstanceStatus.FAILED, InstanceStatus.CANCELLED)) {
            data["completed_at"] = Instant.now().toString()
        }
        strapiApiClient.put("/api/workflow-instances/$documentId", mapOf("data" to data))
    }.then()

    fun updateRetryCount(documentId: String, retryCount: Int): Mono<Void> = Mono.fromCallable {
        strapiApiClient.put("/api/workflow-instances/$documentId", mapOf("data" to mapOf("retry_count" to retryCount)))
    }.then()

    fun updateCurrentNodes(documentId: String, nodeIds: List<String>): Mono<Void> = Mono.fromCallable {
        strapiApiClient.put("/api/workflow-instances/$documentId", mapOf("data" to mapOf("current_node_ids" to nodeIds)))
    }.then()

    fun updateContext(documentId: String, context: Map<String, Any?>): Mono<Void> = Mono.fromCallable {
        // jsonb merge 语义：GET 现有 context → merge → PUT 整体
        val data = strapiApiClient.get("/api/workflow-instances/$documentId").get("data")
        val existing = data?.get("context")?.let {
            mapper.convertValue(it, object : TypeReference<Map<String, Any?>>() {})
        } ?: emptyMap()
        val merged = existing.toMutableMap().apply { putAll(context) }
        strapiApiClient.put("/api/workflow-instances/$documentId", mapOf("data" to mapOf("context" to merged)))
    }.then()

    fun findRunningInstances(): Mono<List<String>> = Mono.fromCallable {
        val root = strapiApiClient.get("/api/workflow-instances?filters[execution_status][\$eq]=running&pagination[pageSize]=500")
        val data = root.get("data") ?: return@fromCallable emptyList()
        data.mapNotNull { it.get("documentId")?.asText() }
    }

    fun updateHeartbeat(documentId: String): Mono<Void> = Mono.fromCallable {
        strapiApiClient.put("/api/workflow-instances/$documentId", mapOf("data" to mapOf("last_heartbeat" to Instant.now().toString())))
    }.then()

    fun appendError(documentId: String, error: Map<String, Any?>): Mono<Void> = Mono.fromCallable {
        // jsonb append 语义：GET 现有 error_log → append → PUT 整体
        val data = strapiApiClient.get("/api/workflow-instances/$documentId").get("data")
        val existing = data?.get("error_log")?.let {
            mapper.convertValue(it, object : TypeReference<List<Map<String, Any?>>>() {})
        } ?: emptyList()
        val appended = existing.toMutableList().apply { add(error) }
        strapiApiClient.put("/api/workflow-instances/$documentId", mapOf("data" to mapOf("error_log" to appended)))
    }.then()

    private fun JsonNode.toInstance(mapper: com.fasterxml.jackson.databind.ObjectMapper): WorkflowInstance {
        val statusStr = get("execution_status")?.asText() ?: "created"
        val context = get("context")?.let {
            mapper.convertValue(it, object : TypeReference<Map<String, Any?>>() {})
        } ?: emptyMap()
        return WorkflowInstance(
            documentId = get("documentId")?.asText() ?: "",
            workflowId = context["workflow_document_id"] as? String ?: "",
            workflowVersion = get("workflow_version")?.asInt() ?: 1,
            status = try { InstanceStatus.valueOf(statusStr.uppercase()) } catch (e: Exception) { InstanceStatus.CREATED },
            currentNodeIds = get("current_node_ids")?.let {
                mapper.convertValue(it, object : TypeReference<List<String>>() {})
            } ?: emptyList(),
            context = context,
            ownerId = get("owner_id")?.asText(),
            startedAt = get("started_at")?.asText(),
            completedAt = get("completed_at")?.asText(),
            lockVersion = get("lock_version")?.asInt() ?: 0,
            retryCount = get("retry_count")?.asInt() ?: 0,
            errorLog = get("error_log")?.let {
                mapper.convertValue(it, object : TypeReference<List<Map<String, Any?>>>() {})
            } ?: emptyList()
        )
    }
}
