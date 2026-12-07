package com.pulse.engine.eventbus

import io.micronaut.context.event.ApplicationEventListener
import io.micronaut.context.event.StartupEvent
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory

@Singleton
class EventBusBootstrap : ApplicationEventListener<StartupEvent> {
    private val logger = LoggerFactory.getLogger(EventBusBootstrap::class.java)

    override fun onApplicationEvent(event: StartupEvent) {
        logger.info("================================================")
        logger.info("  Pulse EventBus started")
        logger.info("  Listening for events on RabbitMQ")
        logger.info("================================================")
    }
}
