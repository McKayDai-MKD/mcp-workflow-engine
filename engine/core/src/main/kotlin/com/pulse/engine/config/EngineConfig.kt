package com.pulse.engine.config

import io.micronaut.context.annotation.ConfigurationProperties

@ConfigurationProperties("pulse.engine")
data class EngineConfig(
    val eventbus: EventBusConfig = EventBusConfig(),
    val executor: ExecutorConfig = ExecutorConfig()
)

data class EventBusConfig(
    val enabled: Boolean = true,
    val webhookEnabled: Boolean = true
)

data class ExecutorConfig(
    val enabled: Boolean = true,
    val concurrency: Int = 5,
    val maxRetries: Int = 3,
    val retryDelayMs: Long = 1000,
    val heartbeatIntervalMs: Long = 30000
)
