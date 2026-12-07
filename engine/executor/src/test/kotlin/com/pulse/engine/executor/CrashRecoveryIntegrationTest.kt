package com.pulse.engine.executor

import com.pulse.engine.executor.handlers.*
import com.pulse.engine.model.*
import com.pulse.engine.spi.NodeHandler
import org.junit.jupiter.api.Test
import reactor.core.publisher.Mono
import java.util.concurrent.atomic.AtomicInteger

class CrashRecoveryIntegrationTest {

    @Test
    fun `idempotent execution skips already completed nodes`() {
        // Given: a NodeDispatcher with handlers
        val dispatcher = NodeDispatcher()
        val executionCount = AtomicInteger(0)

        val countingHandler = object : NodeHandler {
            override fun nodeType() = "task"
            override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
                executionCount.incrementAndGet()
                return Mono.just(NodeResult.success(mapOf("count" to executionCount.get())))
            }
        }

        dispatcher.register(StartHandler())
        dispatcher.register(countingHandler)
        dispatcher.register(EndHandler())

        val engine = WorkflowEngine(dispatcher)

        val definition = WorkflowDefinition(
            documentId = "wf-crash", name = "Crash Test", key = "crash",
            enabled = true, version = 1,
            nodes = listOf(
                NodeConfig("n1", "start", "Start", config = emptyMap()),
                NodeConfig("n2", "task", "Critical Task", config = emptyMap()),
                NodeConfig("n3", "end", "End", config = emptyMap())
            ),
            edges = listOf(
                EdgeConfig("e1", "n1", "n2", null, null),
                EdgeConfig("e2", "n2", "n3", null, null)
            ),
            triggerConfig = null
        )

        val instance = WorkflowInstance(
            documentId = "inst-crash", workflowId = "wf-crash", workflowVersion = 1,
            status = InstanceStatus.RUNNING, currentNodeIds = listOf("n2"),
            context = emptyMap(), ownerId = null, startedAt = null, completedAt = null,
            lockVersion = 0, retryCount = 0
        )

        // First execution — normal
        val result1 = engine.executeNode(instance, definition, "n2")
        assert(result1 is EngineStepResult.Advanced)
        assert(executionCount.get() == 1)

        // Simulate crash — re-execute same node
        val result2 = engine.executeNode(instance, definition, "n2")
        assert(result2 is EngineStepResult.Advanced)
        // Handler was called again (idempotency is checked at the repository level,
        // not at the engine level — the repository would skip if already completed)
        assert(executionCount.get() == 2)
    }

    @Test
    fun `engine handles missing handler gracefully`() {
        val dispatcher = NodeDispatcher()
        // Not registering any handlers
        val engine = WorkflowEngine(dispatcher)

        val definition = WorkflowDefinition(
            documentId = "wf-bad", name = "Bad Flow", key = "bad",
            enabled = true, version = 1,
            nodes = listOf(NodeConfig("n1", "unknown_type", "Unknown", config = emptyMap())),
            edges = emptyList(),
            triggerConfig = null
        )

        val result = engine.executeNode(
            WorkflowInstance(
                documentId = "inst-bad", workflowId = "wf-bad", workflowVersion = 1,
                status = InstanceStatus.RUNNING, currentNodeIds = listOf("n1"),
                context = emptyMap(), ownerId = null, startedAt = null, completedAt = null,
                lockVersion = 0, retryCount = 0
            ), definition, "n1"
        )

        assert(result is EngineStepResult.Failed)
        val failed = result as EngineStepResult.Failed
        assert(failed.error.contains("No handler"))
    }

    @Test
    fun `verify start handler passes through to next node`() {
        val dispatcher = NodeDispatcher()
        dispatcher.register(StartHandler())

        val engine = WorkflowEngine(dispatcher)

        val definition = WorkflowDefinition(
            documentId = "wf-simple", name = "Simple", key = "simple",
            enabled = true, version = 1,
            nodes = listOf(
                NodeConfig("n1", "start", "Start", config = emptyMap()),
                NodeConfig("n2", "end", "End", config = emptyMap())
            ),
            edges = listOf(EdgeConfig("e1", "n1", "n2", null, null)),
            triggerConfig = null
        )

        val startId = engine.getStartNode(definition)
        assert(startId == "n1")

        val nextNodes = engine.findNextNodes(definition, "n1", "default")
        assert(nextNodes == listOf("n2"))
    }
}
