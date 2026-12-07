package com.pulse.engine.eventbus

import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import reactor.core.publisher.Mono

@Singleton
class EventTrigger(
    private val eventMatcher: EventMatcher,
    private val instanceCreator: InstanceCreator,
    private val definitionRepository: DefinitionRepository,
    private val rabbitMQPublisher: RabbitMQPublisher,
    private val waitingInstanceResumer: WaitingInstanceResumer
) {
    private val logger = LoggerFactory.getLogger(EventTrigger::class.java)

    // Reserved payload keys that must NOT leak into the instance's extra context.
    // event_type / entity_id / timestamp come from the Strapi lifecycle payload;
    // content_type / entity / previous_entity / owner_id are shared with the webhook payload.
    private val reservedKeys = setOf(
        "content_type", "entity", "previous_entity", "owner_id",
        "event_type", "entity_id", "timestamp"
    )

    fun trigger(eventType: String, payload: Map<String, Any?>): Mono<Map<String, Any?>> {
        val contentType = payload["content_type"] as? String
        val extraContext = payload.filterKeys { it !in reservedKeys }
        val resumeMono = waitingInstanceResumer.resumeWaitingInstances(eventType, extraContext)

        return definitionRepository.findPublishedByEvent(eventType, contentType)
            .flatMap { workflows ->
                val matching = workflows.filter { wf ->
                    val trigger = wf.triggerConfig ?: return@filter false
                    eventMatcher.matches(trigger, eventType, contentType, payload)
                }

                if (matching.isEmpty()) {
                    logger.info("No matching workflows for event: $eventType")
                    return@flatMap resumeMono.map { resumed ->
                        mapOf(
                            "status" to "no_match",
                            "event" to eventType,
                            "matched_workflows" to 0,
                            "resumed_instances" to resumed
                        )
                    }
                }

                val instancePromises = matching.map { wf ->
                    instanceCreator.createInstance(
                        workflowId = wf.documentId,
                        workflowVersion = wf.version,
                        triggerEvent = eventType,
                        entity = payload["entity"] as? Map<String, Any?>,
                        previousEntity = payload["previous_entity"] as? Map<String, Any?>,
                        ownerId = payload["owner_id"] as? String,
                        extraContext = extraContext,
                        targetContentType = contentType,
                        targetEntityId = (payload["entity"] as? Map<*, *>)?.get("documentId") as? String
                    ).flatMap { instanceId ->
                        rabbitMQPublisher.sendInstanceStart(instanceId).thenReturn(instanceId)
                    }
                }

                Mono.zip(instancePromises) { results ->
                    mapOf(
                        "status" to "triggered",
                        "event" to eventType,
                        "matched_workflows" to matching.size,
                        "instance_ids" to results.map { it as String }
                    )
                }.flatMap { created ->
                    resumeMono.map { resumed -> created + ("resumed_instances" to resumed) }
                }
            }
    }
}
