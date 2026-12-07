package com.pulse.engine.eventbus

import io.micronaut.http.annotation.*
import io.micronaut.http.HttpResponse
import org.slf4j.LoggerFactory
import reactor.core.publisher.Mono

@Controller("/webhook")
class WebhookController(
    private val eventTrigger: EventTrigger
) {
    private val logger = LoggerFactory.getLogger(WebhookController::class.java)

    @Post("/{eventType}")
    fun receive(@PathVariable eventType: String, @Body payload: Map<String, Any?>): Mono<HttpResponse<Map<String, Any?>>> {
        logger.info("Received webhook event: $eventType")
        return eventTrigger.trigger(eventType, payload)
            .map { HttpResponse.ok(it) }
    }
}
