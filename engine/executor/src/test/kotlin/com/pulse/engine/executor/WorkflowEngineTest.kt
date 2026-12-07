package com.pulse.engine.executor

import com.pulse.engine.model.*
import com.pulse.engine.spi.NodeHandler
import org.junit.jupiter.api.Test
import reactor.core.publisher.Mono
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorkflowEngineTest {

    private class TestHandler(type: String, private val result: NodeResult) : NodeHandler {
        private val nodeType = type
        override fun nodeType() = nodeType
        override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
            return Mono.just(result)
        }
    }

    @Test
    fun `should execute linear flow start to end`() {
        val dispatcher = NodeDispatcher()
        dispatcher.register(TestHandler("start", NodeResult.success(mapOf("step" to 1))))
        dispatcher.register(TestHandler("end", NodeResult.success(mapOf("step" to 2))))

        val engine = WorkflowEngine(dispatcher)

        val definition = WorkflowDefinition(
            documentId = "wf-1", name = "Test Flow", key = "test",
            enabled = true, version = 1,
            nodes = listOf(
                NodeConfig("n1", "start", "Start", config = emptyMap()),
                NodeConfig("n2", "end", "End", config = emptyMap())
            ),
            edges = listOf(
                EdgeConfig("e1", "n1", "n2", null, null)
            ),
            triggerConfig = null
        )

        // Test start node
        val result1 = engine.executeNode(WorkflowInstance(
            documentId = "inst-1", workflowId = "wf-1", workflowVersion = 1,
            status = InstanceStatus.RUNNING, currentNodeIds = listOf("n1"),
            context = emptyMap(), ownerId = null, startedAt = null, completedAt = null,
            lockVersion = 0, retryCount = 0
        ), definition, "n1")

        assert(result1 is EngineStepResult.Advanced)
        val advanced = result1 as EngineStepResult.Advanced
        assert(advanced.nextNodeIds == listOf("n2"))
        assert(advanced.output["step"] == 1)

        // Test end node
        val result2 = engine.executeNode(WorkflowInstance(
            documentId = "inst-1", workflowId = "wf-1", workflowVersion = 1,
            status = InstanceStatus.RUNNING, currentNodeIds = listOf("n2"),
            context = mapOf("step" to 1), ownerId = null, startedAt = null, completedAt = null,
            lockVersion = 0, retryCount = 0
        ), definition, "n2")

        assert(result2 is EngineStepResult.Advanced)
        assert((result2 as EngineStepResult.Advanced).nextNodeIds.isEmpty())
    }

    @Test
    fun `should find next nodes by edge condition`() {
        val dispatcher = NodeDispatcher()
        val engine = WorkflowEngine(dispatcher)

        val definition = WorkflowDefinition(
            documentId = "wf-2", name = "Branch", key = "branch",
            enabled = true, version = 1,
            nodes = listOf(
                NodeConfig("n1", "condition", "Check", config = emptyMap()),
                NodeConfig("n2", "task", "Branch True", config = emptyMap()),
                NodeConfig("n3", "task", "Branch False", config = emptyMap())
            ),
            edges = listOf(
                EdgeConfig("e1", "n1", "n2", null, "true"),
                EdgeConfig("e2", "n1", "n3", null, "false")
            ),
            triggerConfig = null
        )

        // Test true branch
        val nextTrue = engine.findNextNodes(definition, "n1", "true")
        assert(nextTrue == listOf("n2")) { "Expected n2 for true branch, got $nextTrue" }

        // Test false branch
        val nextFalse = engine.findNextNodes(definition, "n1", "false")
        assert(nextFalse == listOf("n3")) { "Expected n3 for false branch, got $nextFalse" }
    }

    @Test
    fun `should find start node`() {
        val dispatcher = NodeDispatcher()
        val engine = WorkflowEngine(dispatcher)

        val definition = WorkflowDefinition(
            documentId = "wf-3", name = "Flow", key = "flow",
            enabled = true, version = 1,
            nodes = listOf(
                NodeConfig("a", "task", "First", config = emptyMap()),
                NodeConfig("b", "start", "Begin", config = emptyMap()),
                NodeConfig("c", "end", "Finish", config = emptyMap())
            ),
            edges = listOf(
                EdgeConfig("e1", "b", "a", null, null),
                EdgeConfig("e2", "a", "c", null, null)
            ),
            triggerConfig = null
        )

        val startId = engine.getStartNode(definition)
        assert(startId == "b") { "Expected start node 'b', got $startId" }
    }

    @Test
    fun `unknown node type returns failed`() {
        val dispatcher = NodeDispatcher()
        val engine = WorkflowEngine(dispatcher)

        val definition = WorkflowDefinition(
            documentId = "wf-4", name = "BadFlow", key = "bad",
            enabled = true, version = 1,
            nodes = listOf(
                NodeConfig("n1", "nonexistent", "Bad Node", config = emptyMap())
            ),
            edges = emptyList(),
            triggerConfig = null
        )

        val result = engine.executeNode(WorkflowInstance(
            documentId = "inst-2", workflowId = "wf-4", workflowVersion = 1,
            status = InstanceStatus.RUNNING, currentNodeIds = listOf("n1"),
            context = emptyMap(), ownerId = null, startedAt = null, completedAt = null,
            lockVersion = 0, retryCount = 0
        ), definition, "n1")

        assert(result is EngineStepResult.Failed) { "Expected Failed for unknown node type, got $result" }
    }

    @Test
    fun `parallel node fans out to all branches`() {
        val dispatcher = NodeDispatcher()
        val engine = WorkflowEngine(dispatcher)

        val definition = WorkflowDefinition(
            documentId = "wf-fork", name = "Fork", key = "fork",
            enabled = true, version = 1,
            nodes = listOf(
                NodeConfig("p", "parallel", "Fork", config = emptyMap()),
                NodeConfig("a", "task", "A", config = emptyMap()),
                NodeConfig("b", "task", "B", config = emptyMap()),
                NodeConfig("c", "task", "C", config = emptyMap())
            ),
            edges = listOf(
                EdgeConfig("e1", "p", "a", null, null),
                EdgeConfig("e2", "p", "b", null, null),
                EdgeConfig("e3", "p", "c", null, null)
            ),
            triggerConfig = null
        )

        val next = engine.findNextNodes(definition, "p", "default")
        assertEquals(listOf("a", "b", "c"), next)
    }

    @Test
    fun `isJoinNode returns true only for join type`() {
        val dispatcher = NodeDispatcher()
        val engine = WorkflowEngine(dispatcher)

        val definition = WorkflowDefinition(
            documentId = "wf-join", name = "Join", key = "join",
            enabled = true, version = 1,
            nodes = listOf(
                NodeConfig("j", "join", "Join", config = emptyMap()),
                NodeConfig("t", "task", "Task", config = emptyMap())
            ),
            edges = emptyList(),
            triggerConfig = null
        )

        assertTrue(engine.isJoinNode(definition, "j"))
        assertFalse(engine.isJoinNode(definition, "t"))
        assertFalse(engine.isJoinNode(definition, "missing"))
    }

    @Test
    fun `compensateNode calls handler compensate`() {
        val dispatcher = NodeDispatcher()
        var compensated = false
        val compensatingHandler = object : NodeHandler {
            override fun nodeType() = "task"
            override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
                return Mono.just(NodeResult.success())
            }
            override fun compensate(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<Void> {
                compensated = true
                return Mono.empty()
            }
        }
        dispatcher.register(compensatingHandler)
        val engine = WorkflowEngine(dispatcher)

        val definition = WorkflowDefinition(
            documentId = "wf-c", name = "C", key = "c",
            enabled = true, version = 1,
            nodes = listOf(NodeConfig("t", "task", "Task", config = emptyMap())),
            edges = emptyList(),
            triggerConfig = null
        )

        engine.compensateNode(definition, "t", mutableMapOf()).block()
        assertTrue(compensated)
    }
}
