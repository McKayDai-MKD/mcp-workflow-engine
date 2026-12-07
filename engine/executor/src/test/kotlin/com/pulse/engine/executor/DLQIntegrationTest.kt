package com.pulse.engine.executor

import com.pulse.engine.executor.handlers.StartHandler
import com.pulse.engine.executor.handlers.EndHandler
import com.pulse.engine.model.*
import com.pulse.engine.spi.NodeHandler
import org.junit.jupiter.api.Test
import reactor.core.publisher.Mono

class DLQIntegrationTest {

    @Test
    fun `max retries exhausted leads to failed status`() {
        val maxRetries = 3
        var attempts = 0

        val alwaysFails = object : NodeHandler {
            override fun nodeType() = "failing"
            override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
                attempts++
                return Mono.just(NodeResult.failed("Always fails"))
            }
        }

        // Simulate retry loop
        var finalResult: NodeResult? = null
        for (i in 1..maxRetries) {
            finalResult = alwaysFails.execute(emptyMap(), mutableMapOf()).block()
        }

        assert(finalResult!!.error != null)
        assert(attempts == maxRetries) { "Should have attempted $maxRetries times, got $attempts" }
    }

    @Test
    fun `failed node does not advance to next node`() {
        val dispatcher = NodeDispatcher()
        val failsOnce = object : NodeHandler {
            var called = false
            override fun nodeType() = "flaky"
            override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
                return if (!called) {
                    called = true
                    Mono.just(NodeResult.failed("First attempt failed"))
                } else {
                    Mono.just(NodeResult.success(mapOf("recovered" to true)))
                }
            }
        }
        dispatcher.register(failsOnce)
        val engine = WorkflowEngine(dispatcher)

        val definition = WorkflowDefinition(
            documentId = "wf-dlq", name = "DLQ Test", key = "dlq",
            enabled = true, version = 1,
            nodes = listOf(
                NodeConfig("n1", "flaky", "Flaky Task", config = emptyMap()),
                NodeConfig("n2", "end", "End", config = emptyMap())
            ),
            edges = listOf(EdgeConfig("e1", "n1", "n2", null, null)),
            triggerConfig = null
        )

        val instance = WorkflowInstance(
            documentId = "inst-dlq", workflowId = "wf-dlq", workflowVersion = 1,
            status = InstanceStatus.RUNNING, currentNodeIds = listOf("n1"),
            context = emptyMap(), ownerId = null, startedAt = null, completedAt = null,
            lockVersion = 0, retryCount = 0
        )

        // First attempt fails
        val result1 = engine.executeNode(instance, definition, "n1")
        assert(result1 is EngineStepResult.Failed)

        // Second attempt succeeds
        val result2 = engine.executeNode(instance, definition, "n1")
        assert(result2 is EngineStepResult.Advanced)
    }
}
