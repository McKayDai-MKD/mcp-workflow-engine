package com.pulse.engine.eventbus

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.rabbitmq.client.*
import io.micronaut.context.event.ApplicationEventListener
import io.micronaut.context.event.StartupEvent
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import java.nio.charset.StandardCharsets

@Singleton
class StrapiLifecycleConsumer(
    private val eventTrigger: EventTrigger
) : ApplicationEventListener<StartupEvent> {
    private val logger = LoggerFactory.getLogger(StrapiLifecycleConsumer::class.java)
    private val mapper = jacksonObjectMapper()
    private val EXCHANGE = "pulse.events"
    private val QUEUE = "pulse.strapi.events"
    private val ROUTING_KEY = "strapi.lifecycle"

    override fun onApplicationEvent(event: StartupEvent) {
        logger.info("Pulse EventBus starting strapi.lifecycle consumer...")

        try {
            val factory = ConnectionFactory()
            factory.host = System.getenv("RABBITMQ_HOST") ?: "localhost"
            factory.port = (System.getenv("RABBITMQ_PORT") ?: "5672").toInt()
            factory.username = System.getenv("RABBITMQ_USER") ?: "pulse"
            factory.password = System.getenv("RABBITMQ_PASSWORD") ?: "pulse_dev"

            val connection = factory.newConnection()
            val channel = connection.createChannel()

            channel.exchangeDeclare(EXCHANGE, "topic", true)
            channel.queueDeclare(QUEUE, true, false, false, null)
            channel.queueBind(QUEUE, EXCHANGE, ROUTING_KEY)

            channel.basicConsume(QUEUE, false, { _: String?, delivery: Delivery ->
                val body = String(delivery.body, StandardCharsets.UTF_8)
                logger.info("📥 Received strapi.lifecycle: $body")
                try {
                    @Suppress("UNCHECKED_CAST")
                    val payload = mapper.readValue(body, Map::class.java) as Map<String, Any?>
                    val eventType = payload["event_type"] as? String
                    if (eventType == null) {
                        logger.warn("⚠️ strapi.lifecycle payload missing event_type, skipping")
                        channel.basicAck(delivery.envelope.deliveryTag, false)
                    } else {
                        eventTrigger.trigger(eventType, payload).block()
                        channel.basicAck(delivery.envelope.deliveryTag, false)
                        logger.info("✅ strapi.lifecycle processed: $eventType")
                    }
                } catch (e: Exception) {
                    logger.error("❌ Failed to process strapi.lifecycle: ${e.message}", e)
                    channel.basicNack(delivery.envelope.deliveryTag, false, false)
                }
            }, { _: String? -> })

            logger.info("Pulse EventBus listening on: $QUEUE (routing key $ROUTING_KEY)")
        } catch (e: Exception) {
            logger.error("Failed to start strapi.lifecycle consumer: ${e.message}", e)
        }
    }
}
