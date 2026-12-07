package com.pulse.engine.mcp.server

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.rabbitmq.client.ConnectionFactory
import org.slf4j.LoggerFactory

/**
 * Publishes workflow lifecycle messages to RabbitMQ so the executor picks them up.
 * Reuses the same exchange/routing keys as the engine (`pulse.events`):
 *   - `instance.start`  -> trigger a new instance (body = instance documentId)
 *   - `instance.resume` -> resume a suspended instance (body = {instanceId, input})
 */
class PulseTrigger(
    private val rabbitmqUri: String,
    private val repository: PulseRepository
) {
    private val logger = LoggerFactory.getLogger(PulseTrigger::class.java)
    private val mapper = jacksonObjectMapper()
    private val EXCHANGE = "pulse.events"

    fun triggerWorkflow(workflowKey: String, input: Map<String, Any?>): Map<String, Any?> {
        val wf = repository.getWorkflow(workflowKey)
            ?: return mapOf("error" to "Workflow not found: $workflowKey")

        val workflowId = wf["documentId"] as String
        val version = (wf["version"] as? Number)?.toInt() ?: 1

        val instance = repository.createInstance(workflowId, version, input)
        val instanceId = instance["documentId"] as String

        publish("instance.start", instanceId)
        logger.info("Triggered workflow '$workflowKey' -> instance $instanceId")
        return mapOf("instanceId" to instanceId, "status" to "created", "workflowKey" to workflowKey)
    }

    fun resumeInstance(instanceId: String, input: Map<String, Any?>): Map<String, Any?> {
        val body = mapper.writeValueAsString(mapOf("instanceId" to instanceId, "input" to input))
        publish("instance.resume", body)
        logger.info("Resumed instance $instanceId")
        return mapOf("resumed" to true, "instanceId" to instanceId)
    }

    private fun publish(routingKey: String, body: String) {
        val factory = ConnectionFactory()
        factory.setUri(rabbitmqUri)
        factory.newConnection().use { conn ->
            conn.createChannel().use { ch ->
                ch.basicPublish(EXCHANGE, routingKey, null, body.toByteArray(Charsets.UTF_8))
                logger.info("Published to $EXCHANGE/$routingKey: $body")
            }
        }
    }
}
