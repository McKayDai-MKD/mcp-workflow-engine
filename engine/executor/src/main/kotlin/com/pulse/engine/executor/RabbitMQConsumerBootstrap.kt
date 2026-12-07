package com.pulse.engine.executor

import com.rabbitmq.client.*
import io.micronaut.context.event.ApplicationEventListener
import io.micronaut.context.event.StartupEvent
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import java.nio.charset.StandardCharsets

@Singleton
class RabbitMQConsumerBootstrap(
    private val instanceConsumer: InstanceConsumer
) : ApplicationEventListener<StartupEvent> {
    private val logger = LoggerFactory.getLogger(RabbitMQConsumerBootstrap::class.java)
    private val EXCHANGE = "pulse.events"

    override fun onApplicationEvent(event: StartupEvent) {
        logger.info("================================================")
        logger.info("  Pulse Executor starting RabbitMQ consumer...")
        logger.info("================================================")

        try {
            val factory = ConnectionFactory()
            factory.host = System.getenv("RABBITMQ_HOST") ?: "localhost"
            factory.port = (System.getenv("RABBITMQ_PORT") ?: "5672").toInt()
            factory.username = System.getenv("RABBITMQ_USER") ?: "pulse"
            factory.password = System.getenv("RABBITMQ_PASSWORD") ?: "pulse_dev"

            val connection = factory.newConnection()
            val channel = connection.createChannel()

            // Declare exchange and queues
            channel.exchangeDeclare(EXCHANGE, "topic", true)

            val startQueue = "pulse.instance.start"
            val nodeQueue = "pulse.node.execute"
            val resumeQueue = "pulse.instance.resume"

            channel.queueDeclare(startQueue, true, false, false, null)
            channel.queueBind(startQueue, EXCHANGE, "instance.start")
            channel.queueDeclare(nodeQueue, true, false, false, null)
            channel.queueBind(nodeQueue, EXCHANGE, "node.execute")
            channel.queueDeclare(resumeQueue, true, false, false, null)
            channel.queueBind(resumeQueue, EXCHANGE, "instance.resume")

            val dlqQueue = "pulse.instance.dlq"
            channel.queueDeclare(dlqQueue, true, false, false, null)
            channel.queueBind(dlqQueue, EXCHANGE, "pulse.instance.start.dlq")

            // Delayed exchange for timer / wait-event timeout resume (requires rabbitmq_delayed_message_exchange plugin).
            // Declared on a SEPARATE channel so a missing plugin (unknown exchange type) closes only this
            // channel, not the main consumer channel.
            try {
                val delayedChannel = connection.createChannel()
                delayedChannel.exchangeDeclare("pulse.delayed", "x-delayed-message", true, false, mapOf("x-delayed-type" to "direct"))
                delayedChannel.queueBind(resumeQueue, "pulse.delayed", "instance.resume")
                delayedChannel.close()
                logger.info("Delayed exchange 'pulse.delayed' declared (delayed resume enabled)")
            } catch (e: Exception) {
                logger.error("Failed to declare delayed exchange (is rabbitmq_delayed_message_exchange plugin enabled?): ${e.message}")
            }

            // Consume instance.start
            channel.basicConsume(startQueue, false, { _: String?, delivery: Delivery ->
                val instanceId = String(delivery.body, StandardCharsets.UTF_8)
                logger.info("📥 Received instance.start: $instanceId")
                try {
                    instanceConsumer.handleInstanceStart(instanceId).block()
                    channel.basicAck(delivery.envelope.deliveryTag, false)
                    logger.info("✅ instance.start processed: $instanceId")
                } catch (e: Exception) {
                    logger.error("❌ Failed to process $instanceId: ${e.message}", e)
                    channel.basicNack(delivery.envelope.deliveryTag, false, false)
                }
            }, { _: String? -> })

            // Consume node.execute
            channel.basicConsume(nodeQueue, false, { _: String?, delivery: Delivery ->
                val body = String(delivery.body, StandardCharsets.UTF_8)
                logger.info("📥 Received node.execute: $body")
                try {
                    val msg = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper()
                        .readValue(body, Map::class.java) as Map<String, Any>
                    val instanceId = msg["instanceId"] as String
                    @Suppress("UNCHECKED_CAST")
                    val nodeIds = (msg["nodeIds"] as? List<String>) ?: emptyList()
                    instanceConsumer.handleNodeExecute(instanceId, nodeIds).block()
                    channel.basicAck(delivery.envelope.deliveryTag, false)
                    logger.info("✅ node.execute processed: $instanceId -> $nodeIds")
                } catch (e: Exception) {
                    logger.error("❌ Failed to process node.execute: ${e.message}", e)
                    channel.basicNack(delivery.envelope.deliveryTag, false, false)
                }
            }, { _: String? -> })

            // Consume instance.resume
            channel.basicConsume(resumeQueue, false, { _: String?, delivery: Delivery ->
                val body = String(delivery.body, StandardCharsets.UTF_8)
                logger.info("📥 Received instance.resume: $body")
                try {
                    val msg = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper()
                        .readValue(body, Map::class.java) as Map<String, Any>
                    val instanceId = msg["instanceId"] as String
                    @Suppress("UNCHECKED_CAST")
                    val input = (msg["input"] as? Map<String, Any?>) ?: emptyMap()
                    instanceConsumer.handleInstanceResume(instanceId, input).block()
                    channel.basicAck(delivery.envelope.deliveryTag, false)
                    logger.info("✅ instance.resume processed: $instanceId")
                } catch (e: Exception) {
                    logger.error("❌ Failed to process instance.resume: ${e.message}", e)
                    channel.basicNack(delivery.envelope.deliveryTag, false, false)
                }
            }, { _: String? -> })

            logger.info("Pulse Executor listening on: $startQueue, $nodeQueue, $resumeQueue")
        } catch (e: Exception) {
            logger.error("Failed to start RabbitMQ consumer: ${e.message}", e)
        }
    }
}
