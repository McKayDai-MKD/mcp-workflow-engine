package com.pulse.engine.executor

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.containers.RabbitMQContainer
import org.testcontainers.junit.jupiter.Testcontainers

@Testcontainers
abstract class AbstractIntegrationTest {
    companion object {
        @JvmStatic
        protected val postgres: PostgreSQLContainer<*> = PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("pulse")
            .withUsername("pulse")
            .withPassword("pulse_dev")

        @JvmStatic
        protected val rabbitmq: RabbitMQContainer = RabbitMQContainer("rabbitmq:4-management-alpine")
            .withAdminPassword("pulse_dev")

        @BeforeAll
        @JvmStatic
        fun startContainers() {
            if (!postgres.isRunning) postgres.start()
            if (!rabbitmq.isRunning) rabbitmq.start()
            System.setProperty("r2dbc.datasources.default.url",
                "r2dbc:postgresql://${postgres.host}:${postgres.firstMappedPort}/${postgres.databaseName}")
            System.setProperty("r2dbc.datasources.default.username", postgres.username)
            System.setProperty("r2dbc.datasources.default.password", postgres.password)
            System.setProperty("rabbitmq.uri",
                "amqp://${rabbitmq.adminUsername}:${rabbitmq.adminPassword}@${rabbitmq.host}:${rabbitmq.amqpPort}")
        }

        @AfterAll
        @JvmStatic
        fun stopContainers() {
            // Testcontainers handles cleanup via ryuk
        }
    }
}
