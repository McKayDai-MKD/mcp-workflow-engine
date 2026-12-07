package com.pulse.engine.eventbus

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.pulse.engine.client.StrapiApiClient
import com.pulse.engine.model.TriggerConfig
import com.pulse.engine.model.WorkflowDefinition
import jakarta.inject.Singleton
import reactor.core.publisher.Mono

@Singleton
class DefinitionRepository(private val strapiApiClient: StrapiApiClient) {
    private val mapper = jacksonObjectMapper()

    fun findPublishedByEvent(eventType: String, contentType: String?): Mono<List<WorkflowDefinition>> =
        Mono.fromCallable {
            val root = strapiApiClient.get("/api/workflows?filters[enabled][\$eq]=true&pagination[pageSize]=500")
            val data = root.get("data") ?: return@fromCallable emptyList()
            data.mapNotNull { node ->
                val def = node.toDefinition(mapper)
                val t = def.triggerConfig
                if (t?.event == eventType && (contentType == null || t.contentType == contentType)) def else null
            }
        }

    fun findCronWorkflows(): Mono<List<WorkflowDefinition>> =
        Mono.fromCallable {
            val root = strapiApiClient.get("/api/workflows?filters[enabled][\$eq]=true&pagination[pageSize]=500")
            val data = root.get("data") ?: return@fromCallable emptyList()
            data.mapNotNull { node ->
                val def = node.toDefinition(mapper)
                if (def.triggerConfig?.type == "cron") def else null
            }
        }

    private fun JsonNode.toDefinition(mapper: com.fasterxml.jackson.databind.ObjectMapper): WorkflowDefinition {
        val trigger = if (has("trigger_config") && !get("trigger_config").isNull && !get("trigger_config").isEmpty)
            mapper.convertValue(get("trigger_config"), TriggerConfig::class.java) else null
        return WorkflowDefinition(
            documentId = get("documentId")?.asText() ?: "",
            name = get("name")?.asText() ?: "",
            key = get("key")?.asText() ?: "",
            enabled = get("enabled")?.asBoolean() ?: false,
            version = get("version")?.asInt() ?: 1,
            nodes = emptyList(),
            edges = emptyList(),
            triggerConfig = trigger
        )
    }
}
