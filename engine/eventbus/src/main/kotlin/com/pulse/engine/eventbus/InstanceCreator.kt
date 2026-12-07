package com.pulse.engine.eventbus

import com.pulse.engine.client.StrapiApiClient
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import reactor.core.publisher.Mono
import java.time.Instant

@Singleton
class InstanceCreator(private val strapiApiClient: StrapiApiClient) {
    private val logger = LoggerFactory.getLogger(InstanceCreator::class.java)

    fun createInstance(
        workflowId: String,
        workflowVersion: Int,
        triggerEvent: String,
        entity: Map<String, Any?>?,
        previousEntity: Map<String, Any?>?,
        ownerId: String?,
        extraContext: Map<String, Any?> = emptyMap(),
        targetContentType: String? = null,
        targetEntityId: String? = null
    ): Mono<String> = Mono.fromCallable {
        val context = mutableMapOf<String, Any?>(
            "trigger_event" to triggerEvent,
            "triggered_at" to Instant.now().toString(),
            "workflow_document_id" to workflowId
        )
        ownerId?.let { context["owner_id"] = it }
        if (entity != null) context["entity"] = entity
        if (previousEntity != null) context["previous_entity"] = previousEntity
        targetContentType?.let { context["target_content_type"] = it }
        targetEntityId?.let { context["target_entity_id"] = it }
        context.putAll(extraContext)

        val body = mapOf(
            "workflowId" to workflowId,
            "workflowVersion" to workflowVersion,
            "context" to context
        )
        val root = strapiApiClient.post("/api/workflow-editor/workflow-instances", body)
        root.get("documentId")?.asText()
            ?: throw IllegalStateException("create instance failed: $root")
    }
}
