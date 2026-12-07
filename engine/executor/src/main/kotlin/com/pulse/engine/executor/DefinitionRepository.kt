package com.pulse.engine.executor

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.pulse.engine.client.StrapiApiClient
import com.pulse.engine.model.*
import jakarta.inject.Singleton
import reactor.core.publisher.Mono

@Singleton
class DefinitionRepository(private val strapiApiClient: StrapiApiClient) {
    private val mapper = jacksonObjectMapper()

    fun findById(documentId: String, version: Int): Mono<WorkflowDefinition?> =
        Mono.fromCallable {
            val data = strapiApiClient.get("/api/workflows/$documentId").get("data")
            if (data == null || data.isNull) null else data.toDefinition(mapper)
        }

    fun findPublishedByEvent(eventType: String, contentType: String?): Mono<List<WorkflowDefinition>> =
        Mono.fromCallable {
            val root = strapiApiClient.get("/api/workflows?pagination[pageSize]=500")
            val data = root.get("data") ?: return@fromCallable emptyList()
            data.mapNotNull { node ->
                val def = node.toDefinition(mapper)
                val t = def.triggerConfig
                if (t?.event == eventType && (contentType == null || t.contentType == contentType)) def else null
            }
        }

    fun findByKey(key: String): Mono<WorkflowDefinition?> =
        Mono.fromCallable {
            val root = strapiApiClient.get("/api/workflows?filters[key][\$eq]=$key")
            val data = root.get("data") ?: return@fromCallable null
            if (data.isEmpty) null else data.get(0).toDefinition(mapper)
        }

    private fun JsonNode.toDefinition(mapper: com.fasterxml.jackson.databind.ObjectMapper): WorkflowDefinition {
        val nodes = if (has("nodes") && !get("nodes").isNull)
            mapper.convertValue(get("nodes"), object : TypeReference<List<NodeConfig>>() {}) else emptyList()
        val edges = if (has("edges") && !get("edges").isNull)
            mapper.convertValue(get("edges"), object : TypeReference<List<EdgeConfig>>() {}) else emptyList()
        val trigger = if (has("trigger_config") && !get("trigger_config").isNull && !get("trigger_config").isEmpty)
            mapper.convertValue(get("trigger_config"), TriggerConfig::class.java) else null
        return WorkflowDefinition(
            documentId = get("documentId")?.asText() ?: "",
            name = get("name")?.asText() ?: "",
            key = get("key")?.asText() ?: "",
            enabled = get("enabled")?.asBoolean() ?: false,
            version = get("version")?.asInt() ?: 1,
            nodes = nodes,
            edges = edges,
            triggerConfig = trigger
        )
    }
}
