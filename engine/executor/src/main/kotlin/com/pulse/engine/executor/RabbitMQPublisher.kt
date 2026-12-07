package com.pulse.engine.executor

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.rabbitmq.client.AMQP
import com.rabbitmq.client.ConnectionFactory
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import reactor.core.publisher.Mono

@Singleton
class RabbitMQPublisher {
    private val logger = LoggerFactory.getLogger(RabbitMQPublisher::class.java)
    private val mapper: ObjectMapper = jacksonObjectMapper()

    private val exchange = "pulse.events"
    private val delayedExchange = "pulse.delayed"

    fun sendNodeExecute(instanceId: String, nodeIds: List<String>): Mono<Void> {
        return Mono.defer {
            val message = mapper.writeValueAsString(mapOf("instanceId" to instanceId, "nodeIds" to nodeIds))
            publish("node.execute", message)
            Mono.empty()
        }
    }

    fun sendInstanceStart(instanceId: String): Mono<Void> {
        return Mono.defer {
            publish("instance.start", instanceId)
            Mono.empty()
        }
    }

    fun scheduleDelayedResume(instanceId: String, delaySeconds: Long, input: Map<String, Any?>): Mono<Void> {
        return Mono.defer {
            val message = mapper.writeValueAsString(mapOf("instanceId" to instanceId, "input" to input))
            publishDelayed("instance.resume", message, delaySeconds * 1000)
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

    fun sendToDLQ(instanceId: String, reason: String): Mono<Void> {
        return Mono.defer {
            val message = mapper.writeValueAsString(
                mapOf(
                    "instanceId" to instanceId,
                    "reason" to reason,
                    "timestamp" to java.time.Instant.now().toString()
                )
            )
            publish("pulse.instance.start.dlq", message)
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
                logger.debug("Published to $routingKey: $body")
            }
        }
    }

    private fun publishDelayed(routingKey: String, body: String, delayMillis: Long) {
        val factory = ConnectionFactory()
        factory.host = System.getenv("RABBITMQ_HOST") ?: "localhost"
        factory.port = (System.getenv("RABBITMQ_PORT") ?: "5672").toInt()
        factory.username = System.getenv("RABBITMQ_USER") ?: "pulse"
        factory.password = System.getenv("RABBITMQ_PASSWORD") ?: "pulse_dev"

        val conn = factory.newConnection()
        conn.use { connection ->
            val channel = connection.createChannel()
            channel.use { ch ->
                val props = AMQP.BasicProperties.Builder()
                    .headers(mapOf("x-delay" to delayMillis))
                    .build()
                ch.basicPublish(delayedExchange, routingKey, props, body.toByteArray(Charsets.UTF_8))
                logger.debug("Published delayed ($delayMillis ms) to $routingKey: $body")
            }
        }
    }
}
