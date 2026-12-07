package com.pulse.engine.executor

import com.pulse.engine.client.StrapiApiClient
import jakarta.inject.Singleton
import reactor.core.publisher.Mono

@Singleton
class ExecutionRecorder(private val strapiApiClient: StrapiApiClient) {

    fun findCompleted(instanceDocumentId: String, nodeId: String): Mono<Boolean> = Mono.fromCallable {
        val root = strapiApiClient.get("/api/workflow-editor/instances/$instanceDocumentId/executions")
        val data = root.get("data") ?: return@fromCallable false
        data.any { it.get("nodeId")?.asText() == nodeId && it.get("status")?.asText() == "completed" }
    }

    fun record(
        instanceDocumentId: String,
        nodeId: String,
        nodeType: String,
        input: Map<String, Any?>,
        output: Map<String, Any?>?,
        errorMessage: String?
    ): Mono<Void> = Mono.fromCallable {
        val body = mutableMapOf<String, Any?>(
            "nodeId" to nodeId,
            "nodeType" to nodeType,
            "status" to (if (errorMessage != null) "failed" else "completed"),
            "input" to input,
            "output" to (output ?: emptyMap<String, Any?>())
        )
        if (errorMessage != null) body["errorMessage"] = errorMessage
        strapiApiClient.post("/api/workflow-editor/instances/$instanceDocumentId/executions", body)
    }.then()
}
