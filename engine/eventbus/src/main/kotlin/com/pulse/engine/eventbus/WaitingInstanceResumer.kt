package com.pulse.engine.eventbus

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.pulse.engine.client.StrapiApiClient
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import reactor.core.publisher.Mono

@Singleton
class WaitingInstanceResumer(
    private val strapiApiClient: StrapiApiClient,
    private val rabbitMQPublisher: RabbitMQPublisher
) {
    private val logger = LoggerFactory.getLogger(WaitingInstanceResumer::class.java)
    private val mapper = jacksonObjectMapper()

    fun resumeWaitingInstances(eventType: String, input: Map<String, Any?>): Mono<Int> = Mono.fromCallable {
        val root = strapiApiClient.get("/api/workflow-instances?filters[execution_status][\$eq]=suspended&pagination[pageSize]=500")
        val data = root.get("data") ?: return@fromCallable 0
        val ids = data.mapNotNull { node ->
            val context = node.get("context")?.let {
                mapper.convertValue(it, object : TypeReference<Map<String, Any?>>() {})
            } ?: emptyMap()
            if (context["waiting_for_event"] == eventType) node.get("documentId")?.asText() else null
        }
        if (ids.isEmpty()) {
            logger.info("No suspended instances waiting for event: $eventType")
            0
        } else {
            ids.forEach { id -> rabbitMQPublisher.sendInstanceResume(id, input).block() }
            logger.info("Resumed ${ids.size} instances waiting for $eventType")
            ids.size
        }
    }
}
