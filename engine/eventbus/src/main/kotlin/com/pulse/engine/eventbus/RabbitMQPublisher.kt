package com.pulse.engine.eventbus

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.rabbitmq.client.ConnectionFactory
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import reactor.core.publisher.Mono

@Singleton
class RabbitMQPublisher {
    private val logger = LoggerFactory.getLogger(RabbitMQPublisher::class.java)
    private val mapper = jacksonObjectMapper()
    private val exchange = "pulse.events"

    fun sendInstanceStart(instanceId: String): Mono<Void> {
        return Mono.defer {
            publish("instance.start", instanceId)
            Mono.empty()
        }
    }

    fun sendInstanceResume(instanceId: String, input: Map<String, Any?>): Mono<Void> {
        return Mono.defer {
            val message = mapper.writeValueAsString(mapOf("instanceId" to instanceId, "input" to input))
            publish("instance.resume", message)
            Mono.empty()
        }
    }

    private fun publish(routingKey: String, body: String) {
        val factory = ConnectionFactory()
        factory.host = System.getenv("RABBITMQ_HOST") ?: "localhost"
        factory.port = (System.getenv("RABBITMQ_PORT") ?: "5672").toInt()
        factory.username = System.getenv("RABBITMQ_USER") ?: "pulse"
        factory.password = System.getenv("RABBITMQ_PASSWORD") ?: "pulse_dev"

        val conn = factory.newConnection()
        conn.use { connection ->
            val channel = connection.createChannel()
            channel.use { ch ->
                ch.basicPublish(exchange, routingKey, null, body.toByteArray(Charsets.UTF_8))
                logger.info("Published $routingKey: $body")
            }
        }
    }
}
