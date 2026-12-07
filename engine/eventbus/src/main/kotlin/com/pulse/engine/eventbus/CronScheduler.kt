package com.pulse.engine.eventbus

import io.micronaut.context.event.ApplicationEventListener
import io.micronaut.context.event.StartupEvent
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@Singleton
class CronScheduler(
    private val definitionRepository: DefinitionRepository,
    private val instanceCreator: InstanceCreator,
    private val rabbitMQPublisher: RabbitMQPublisher
) : ApplicationEventListener<StartupEvent> {
    private val logger = LoggerFactory.getLogger(CronScheduler::class.java)
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private val lastFired = ConcurrentHashMap<String, String>()

    override fun onApplicationEvent(event: StartupEvent) {
        scheduler.scheduleAtFixedRate({ cronTick() }, 10, 60, TimeUnit.SECONDS)
        logger.info("Cron scheduler started (every 60s)")
    }

    private fun cronTick() {
        try {
            val now = LocalDateTime.now()
            val workflows = definitionRepository.findCronWorkflows().block() ?: emptyList()
            for (wf in workflows) {
                val cron = wf.triggerConfig?.cron ?: continue
                if (CronExpression(cron).matches(now) && !alreadyFired(wf.documentId, now)) {
                    fire(wf)
                }
            }
        } catch (e: Exception) {
            logger.error("Cron tick failed: ${e.message}")
        }
    }

    private fun alreadyFired(documentId: String, now: LocalDateTime): Boolean {
        val minute = now.truncatedTo(ChronoUnit.MINUTES).toString()
        val prev = lastFired.putIfAbsent(documentId, minute)
        return prev == minute
    }

    private fun fire(wf: com.pulse.engine.model.WorkflowDefinition) {
        try {
            val instanceId = instanceCreator.createInstance(
                workflowId = wf.documentId,
                workflowVersion = wf.version,
                triggerEvent = "cron",
                entity = null,
                previousEntity = null,
                ownerId = null,
                extraContext = emptyMap()
            ).block()
            if (instanceId != null) {
                rabbitMQPublisher.sendInstanceStart(instanceId).block()
                logger.info("Cron fired workflow ${wf.name}: instance $instanceId")
            }
        } catch (e: Exception) {
            logger.error("Failed to fire cron workflow ${wf.documentId}: ${e.message}")
        }
    }
}
