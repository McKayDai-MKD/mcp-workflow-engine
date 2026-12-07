package com.pulse.engine.executor

import io.micronaut.context.event.ApplicationEventListener
import io.micronaut.context.event.StartupEvent
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@Singleton
class HeartbeatScheduler(
    private val instanceRepository: InstanceRepository
) : ApplicationEventListener<StartupEvent> {
    private val logger = LoggerFactory.getLogger(HeartbeatScheduler::class.java)
    private val scheduler = Executors.newSingleThreadScheduledExecutor()

    override fun onApplicationEvent(event: StartupEvent) {
        scheduler.scheduleAtFixedRate(
            { heartbeatTick() },
            10, 30, TimeUnit.SECONDS
        )
        logger.info("Heartbeat scheduler started (every 30s)")
    }

    private fun heartbeatTick() {
        try {
            val ids = instanceRepository.findRunningInstances().block() ?: emptyList()
            ids.forEach { instanceRepository.updateHeartbeat(it).block() }
            if (ids.isNotEmpty()) logger.debug("Updated heartbeat for ${ids.size} running instances")
        } catch (e: Exception) {
            logger.error("Heartbeat update failed: ${e.message}")
        }
    }
}
