# Parallel/Join 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在现有「事件驱动分段执行」模型上实现 `parallel` fan-out 与 `join` 汇聚（ALL/ANY/N，含主动取消+补偿）。

**Architecture:** 新增纯逻辑类 `ForkJoinCoordinator` 封装 join 的到达判定/触发/取消；`WorkflowEngine.findNextNodes` 为 `parallel` 节点返回所有出边；`InstanceConsumer.processStep` 在循环内调用 coordinator，把 join 状态存进实例 context（`_join_arrivals` / `_join_fired`）。不重构执行循环（逻辑 fan-out，循环顺序执行）。

**Tech Stack:** Kotlin 21, Micronaut 4, Reactor, JUnit 5, kotlin.test。

---

## 文件结构

| 文件 | 职责 |
|------|------|
| `executor/src/main/kotlin/com/pulse/engine/executor/ForkJoinCoordinator.kt` | 新建：join 到达判定/触发/取消（纯逻辑，可单测） |
| `executor/src/main/kotlin/com/pulse/engine/executor/WorkflowEngine.kt` | 修改：parallel fan-out、`isJoinNode`、`compensateNode` |
| `executor/src/main/kotlin/com/pulse/engine/executor/InstanceConsumer.kt` | 修改：processStep 接入 coordinator、取消+补偿、持久化 join 状态 |
| `executor/src/main/kotlin/com/pulse/engine/executor/handlers/JoinHandler.kt` | 修改：简化 output（去掉误导性的 `all_branches_complete`） |
| `executor/src/test/kotlin/com/pulse/engine/executor/ForkJoinCoordinatorTest.kt` | 新建：coordinator 单测 |
| `executor/src/test/kotlin/com/pulse/engine/executor/WorkflowEngineTest.kt` | 修改：加 parallel fan-out / isJoinNode / compensateNode 测试 |
| `executor/src/test/kotlin/com/pulse/engine/executor/handlers/JoinHandlerTest.kt` | 修改：对齐新 JoinHandler output |

---

## Task 1: ForkJoinCoordinator（核心逻辑）

**Files:**
- Create: `pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/ForkJoinCoordinator.kt`
- Test: `pulse-engine/executor/src/test/kotlin/com/pulse/engine/executor/ForkJoinCoordinatorTest.kt`

- [ ] **Step 1: 写失败的测试**

创建 `ForkJoinCoordinatorTest.kt`：

```kotlin
package com.pulse.engine.executor

import com.pulse.engine.model.*
import org.junit.jupiter.api.Test
import kotlin.test.*

class ForkJoinCoordinatorTest {

    private fun definition(joinConfig: Map<String, Any?> = mapOf("strategy" to "ALL")): WorkflowDefinition {
        return WorkflowDefinition(
            documentId = "wf", name = "wf", key = "wf", enabled = true, version = 1,
            nodes = listOf(
                NodeConfig("p", "parallel", "Parallel", config = emptyMap()),
                NodeConfig("a", "task", "A", config = emptyMap()),
                NodeConfig("b", "task", "B", config = emptyMap()),
                NodeConfig("c", "task", "C", config = emptyMap()),
                NodeConfig("j", "join", "Join", config = joinConfig),
                NodeConfig("end", "end", "End", config = emptyMap())
            ),
            edges = listOf(
                EdgeConfig("ep-a", "p", "a"),
                EdgeConfig("ep-b", "p", "b"),
                EdgeConfig("ep-c", "p", "c"),
                EdgeConfig("ea-j", "a", "j"),
                EdgeConfig("eb-j", "b", "j"),
                EdgeConfig("ec-j", "c", "j"),
                EdgeConfig("ej-end", "j", "end")
            ),
            triggerConfig = null
        )
    }

    @Test
    fun `ALL fires only after all branches arrive`() {
        val coord = ForkJoinCoordinator()
        val def = definition(mapOf("strategy" to "ALL"))
        var state = JoinState()

        val o1 = coord.onArrival(def, "j", "a", state); state = o1.state
        assertFalse(o1.decision.fire)
        val o2 = coord.onArrival(def, "j", "b", state); state = o2.state
        assertFalse(o2.decision.fire)
        val o3 = coord.onArrival(def, "j", "c", state); state = o3.state
        assertTrue(o3.decision.fire)
        assertTrue(o3.decision.cancelNodeIds.isEmpty())
    }

    @Test
    fun `ANY fires on first arrival and cancels the rest`() {
        val coord = ForkJoinCoordinator()
        val def = definition(mapOf("strategy" to "ANY"))
        val o = coord.onArrival(def, "j", "a", JoinState())
        assertTrue(o.decision.fire)
        assertEquals(listOf("b", "c"), o.decision.cancelNodeIds.sorted())
    }

    @Test
    fun `N fires when n branches arrive and cancels the rest`() {
        val coord = ForkJoinCoordinator()
        val def = definition(mapOf("strategy" to "N", "n" to 2))
        var state = JoinState()

        val o1 = coord.onArrival(def, "j", "a", state); state = o1.state
        assertFalse(o1.decision.fire)
        val o2 = coord.onArrival(def, "j", "b", state); state = o2.state
        assertTrue(o2.decision.fire)
        assertEquals(listOf("c"), o2.decision.cancelNodeIds)
    }

    @Test
    fun `duplicate arrival is deduped`() {
        val coord = ForkJoinCoordinator()
        val def = definition(mapOf("strategy" to "ALL"))
        var state = JoinState()

        state = coord.onArrival(def, "j", "a", state).state
        state = coord.onArrival(def, "j", "a", state).state  // duplicate
        val o = coord.onArrival(def, "j", "b", state)
        // still not fired: a(dup) + b = 2 arrivals < 3
        assertFalse(o.decision.fire)
        assertEquals(2, o.state.arrivals["j"]!!.size)
    }

    @Test
    fun `fired join never fires again`() {
        val coord = ForkJoinCoordinator()
        val def = definition(mapOf("strategy" to "ANY"))
        var state = JoinState()

        state = coord.onArrival(def, "j", "a", state).state  // fires
        assertTrue("j" in state.fired)
        val o = coord.onArrival(def, "j", "b", state)  // late arrival after fire
        assertFalse(o.decision.fire)
    }

    @Test
    fun `N defaults to total when n missing`() {
        val coord = ForkJoinCoordinator()
        val def = definition(mapOf("strategy" to "N"))  // no n -> behaves like ALL (total=3)
        var state = JoinState()

        state = coord.onArrival(def, "j", "a", state).state
        state = coord.onArrival(def, "j", "b", state).state
        val o = coord.onArrival(def, "j", "c", state)
        assertTrue(o.decision.fire)
    }

    @Test
    fun `fromContext and toContextPatch round trip`() {
        val state = JoinState(
            arrivals = mapOf("j" to listOf("a", "b")),
            fired = listOf("j")
        )
        val patch = JoinState.toContextPatch(state)
        val restored = JoinState.fromContext(patch)
        assertEquals(state, restored)
    }

    @Test
    fun `fromContext handles empty context`() {
        val restored = JoinState.fromContext(emptyMap())
        assertEquals(JoinState(), restored)
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

Run: `cd ./pulse-engine && ./gradlew :executor:test --tests "com.pulse.engine.executor.ForkJoinCoordinatorTest"`
Expected: FAIL — `ForkJoinCoordinator` / `JoinState` 未定义（编译错误）。

- [ ] **Step 3: 实现 ForkJoinCoordinator**

创建 `ForkJoinCoordinator.kt`：

```kotlin
package com.pulse.engine.executor

import com.pulse.engine.model.WorkflowDefinition
import jakarta.inject.Singleton

@Singleton
class ForkJoinCoordinator {

    fun onArrival(
        definition: WorkflowDefinition,
        joinNodeId: String,
        completedSourceId: String,
        state: JoinState
    ): JoinOutcome {
        if (joinNodeId in state.fired) {
            return JoinOutcome(JoinDecision(fire = false, cancelNodeIds = emptyList()), state)
        }

        val joinNode = definition.nodes.find { it.id == joinNodeId }
        val strategy = (joinNode?.config?.get("strategy") as? String) ?: "ALL"
        val strategyUpper = strategy.uppercase()
        val incomingSources = definition.edges.filter { it.target == joinNodeId }.map { it.source }
        val total = incomingSources.size
        val n = (joinNode?.config?.get("n") as? Number)?.toInt() ?: total

        val current = state.arrivals[joinNodeId] ?: emptyList()
        val newArrivals = if (completedSourceId in current) current else current + completedSourceId
        val arrivedCount = newArrivals.size

        val fire = when (strategyUpper) {
            "ANY" -> arrivedCount >= 1
            "N" -> arrivedCount >= n
            else -> arrivedCount >= total
        }

        if (!fire) {
            val newState = state.copy(arrivals = state.arrivals + (joinNodeId to newArrivals))
            return JoinOutcome(JoinDecision(fire = false, cancelNodeIds = emptyList()), newState)
        }

        val pending = incomingSources.filter { it !in newArrivals }
        val cancelNodeIds = if (strategyUpper == "ALL") emptyList() else pending
        val newState = JoinState(
            arrivals = state.arrivals + (joinNodeId to newArrivals),
            fired = state.fired + joinNodeId
        )
        return JoinOutcome(JoinDecision(fire = true, cancelNodeIds = cancelNodeIds), newState)
    }
}

data class JoinState(
    val arrivals: Map<String, List<String>> = emptyMap(),
    val fired: List<String> = emptyList()
) {
    companion object {
        fun fromContext(context: Map<String, Any?>): JoinState {
            val arrivalsRaw = context["_join_arrivals"] as? Map<*, *> ?: emptyMap<Any, Any>()
            val arrivals: Map<String, List<String>> = arrivalsRaw.mapNotNull { (k, v) ->
                val key = k?.toString() ?: return@mapNotNull null
                val list = (v as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                key to list
            }.toMap()
            val fired = (context["_join_fired"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
            return JoinState(arrivals = arrivals, fired = fired)
        }

        fun toContextPatch(state: JoinState): Map<String, Any?> = mapOf(
            "_join_arrivals" to state.arrivals,
            "_join_fired" to state.fired
        )
    }
}

data class JoinDecision(
    val fire: Boolean,
    val cancelNodeIds: List<String>
)

data class JoinOutcome(
    val decision: JoinDecision,
    val state: JoinState
)
```

- [ ] **Step 4: 运行测试确认通过**

Run: `cd ./pulse-engine && ./gradlew :executor:test --tests "com.pulse.engine.executor.ForkJoinCoordinatorTest"`
Expected: PASS（9 个测试）。

- [ ] **Step 5: 提交**

```bash
cd .
git add pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/ForkJoinCoordinator.kt \
        pulse-engine/executor/src/test/kotlin/com/pulse/engine/executor/ForkJoinCoordinatorTest.kt
git commit -m "feat: add ForkJoinCoordinator for parallel/join aggregation"
```

---

## Task 2: WorkflowEngine 并行 fan-out + isJoinNode + compensateNode

**Files:**
- Modify: `pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/WorkflowEngine.kt`
- Test: `pulse-engine/executor/src/test/kotlin/com/pulse/engine/executor/WorkflowEngineTest.kt`

- [ ] **Step 1: 写失败的测试**

在 `WorkflowEngineTest.kt` 末尾（`unknown node type returns failed` 测试之后、类结束 `}` 之前）追加：

```kotlin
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
```

- [ ] **Step 2: 运行测试确认失败**

Run: `cd ./pulse-engine && ./gradlew :executor:test --tests "com.pulse.engine.executor.WorkflowEngineTest"`
Expected: FAIL — `isJoinNode` / `compensateNode` 未定义；`parallel node fans out` 断言失败（当前返回单边）。

- [ ] **Step 3: 实现**

修改 `WorkflowEngine.kt`：

1. 顶部加 import（在 `import com.pulse.engine.model.*` 之后）：

```kotlin
import reactor.core.publisher.Mono
```

2. 替换 `findNextNodes` 方法体（当前 46-57 行）：

```kotlin
    fun findNextNodes(definition: WorkflowDefinition, currentNodeId: String, nextLabel: String): List<String> {
        val node = definition.nodes.find { it.id == currentNodeId }
        val outgoingEdges = definition.edges.filter { it.source == currentNodeId }
        if (outgoingEdges.isEmpty()) return emptyList()

        // parallel: fan out to all branches
        if (node?.type == "parallel") {
            return outgoingEdges.map { it.target }
        }

        val matchedEdge = outgoingEdges.find { it.condition == nextLabel || it.label == nextLabel }
            // fallback 1: 无 condition 且无 label 的边
            ?: outgoingEdges.firstOrNull { it.condition == null && it.label == null }
            // fallback 2: 只有一条出边时，直接走它（处理 resume 等 label 不匹配 default 的情况）
            ?: outgoingEdges.singleOrNull()

        return if (matchedEdge != null) listOf(matchedEdge.target) else emptyList()
    }

    fun isJoinNode(definition: WorkflowDefinition, nodeId: String): Boolean {
        return definition.nodes.find { it.id == nodeId }?.type == "join"
    }

    fun compensateNode(definition: WorkflowDefinition, nodeId: String, context: MutableMap<String, Any?>): Mono<Void> {
        val node = definition.nodes.find { it.id == nodeId } ?: return Mono.empty()
        val handler = nodeDispatcher.getHandler(node.type) ?: return Mono.empty()
        return handler.compensate(node.config, context)
    }
```

- [ ] **Step 4: 运行测试确认通过**

Run: `cd ./pulse-engine && ./gradlew :executor:test --tests "com.pulse.engine.executor.WorkflowEngineTest"`
Expected: PASS（原有 5 个 + 新增 3 个）。

- [ ] **Step 5: 提交**

```bash
cd .
git add pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/WorkflowEngine.kt \
        pulse-engine/executor/src/test/kotlin/com/pulse/engine/executor/WorkflowEngineTest.kt
git commit -m "feat: parallel fan-out and join helpers in WorkflowEngine"
```

---

## Task 3: InstanceConsumer.processStep 接入 coordinator

**Files:**
- Modify: `pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/InstanceConsumer.kt`

- [ ] **Step 1: 注入 ForkJoinCoordinator**

在 `InstanceConsumer` 构造函数的参数列表里（`private val rabbitMQPublisher: RabbitMQPublisher` 之后）加：

```kotlin
    private val forkJoinCoordinator: ForkJoinCoordinator
```

完整构造函数变为：

```kotlin
class InstanceConsumer(
    private val workflowEngine: WorkflowEngine,
    private val instanceRepository: InstanceRepository,
    private val definitionRepository: DefinitionRepository,
    private val executionRecorder: ExecutionRecorder,
    private val rabbitMQPublisher: RabbitMQPublisher,
    private val forkJoinCoordinator: ForkJoinCoordinator
) {
```

- [ ] **Step 2: 重写 processStep 的循环与状态处理**

将 `processStep` 方法整体替换为以下实现（覆盖原 70-153 行）：

```kotlin
    private fun processStep(instanceId: String): Mono<Void> {
        return Mono.fromCallable {
            val instance = instanceRepository.findById(instanceId).block()
                ?: throw IllegalStateException("Instance not found: $instanceId")

            if (instance.status in listOf(InstanceStatus.COMPLETED, InstanceStatus.FAILED, InstanceStatus.CANCELLED)) {
                logger.info("Instance $instanceId is in terminal state: ${instance.status}, skipping")
                return@fromCallable
            }

            val wfDocId = instance.context["workflow_document_id"] as? String
                ?: throw IllegalStateException("No workflow_document_id in instance context")
            val definition = definitionRepository.findById(wfDocId, instance.workflowVersion).block()
                ?: throw IllegalStateException("Definition not found: $wfDocId")

            val currentNodeIds = if (instance.currentNodeIds.isEmpty()) {
                listOf(workflowEngine.getStartNode(definition))
            } else {
                instance.currentNodeIds
            }

            instanceRepository.updateStatus(instance.documentId, InstanceStatus.RUNNING).block()

            logger.info("Executing nodes: $currentNodeIds for instance $instanceId")
            var joinState = JoinState.fromContext(instance.context)
            val cancelledNodeIds = mutableSetOf<String>()
            var allNextNodes = mutableListOf<String>()
            var shouldSuspend = false
            var hasError = false
            var allOutput = mutableMapOf<String, Any?>()

            for (nodeId in currentNodeIds) {
                if (nodeId in cancelledNodeIds) {
                    logger.info("Node $nodeId cancelled by join, skipping")
                    continue
                }
                val alreadyExecuted = executionRecorder.findCompleted(instance.documentId, nodeId).block()
                if (alreadyExecuted == true) {
                    logger.info("Node $nodeId already executed, skipping")
                    continue
                }

                val result = workflowEngine.executeNode(instance, definition, nodeId)
                when (result) {
                    is EngineStepResult.Advanced -> {
                        allOutput.putAll(result.output)
                        for (nextId in result.nextNodeIds) {
                            if (workflowEngine.isJoinNode(definition, nextId)) {
                                val outcome = forkJoinCoordinator.onArrival(definition, nextId, nodeId, joinState)
                                joinState = outcome.state
                                if (outcome.decision.fire && nextId !in allNextNodes) {
                                    allNextNodes.add(nextId)
                                }
                                cancelledNodeIds.addAll(outcome.decision.cancelNodeIds)
                            } else {
                                if (nextId !in allNextNodes) allNextNodes.add(nextId)
                            }
                        }
                    }
                    is EngineStepResult.Suspended -> {
                        allOutput.putAll(result.output)
                        shouldSuspend = true
                    }
                    is EngineStepResult.Failed -> {
                        hasError = true
                        allOutput.putAll(result.output)
                        instanceRepository.appendError(instance.documentId, mapOf(
                            "nodeId" to result.nodeId,
                            "error" to result.error
                        )).block()
                    }
                    is EngineStepResult.NoMoreNodes -> {}
                }
            }

            // 主动取消 + 补偿未到达分支（ANY/N 触发时）
            for (cancelledId in cancelledNodeIds) {
                workflowEngine.compensateNode(definition, cancelledId, instance.context.toMutableMap()).block()
            }

            // 持久化合并后的 context（节点输出 + join 状态）
            val contextPatch = allOutput.toMutableMap()
            contextPatch.putAll(JoinState.toContextPatch(joinState))
            if (contextPatch.isNotEmpty()) {
                instanceRepository.updateContext(instance.documentId, contextPatch).block()
            }

            when {
                hasError -> {
                    instanceRepository.updateStatus(instance.documentId, InstanceStatus.FAILED).block()
                    logger.warn("Instance $instanceId FAILED")
                }
                shouldSuspend -> {
                    instanceRepository.updateCurrentNodes(instance.documentId, currentNodeIds).block()
                    instanceRepository.updateStatus(instance.documentId, InstanceStatus.SUSPENDED).block()
                    logger.info("Instance $instanceId SUSPENDED")
                }
                allNextNodes.isEmpty() -> {
                    instanceRepository.updateStatus(instance.documentId, InstanceStatus.COMPLETED).block()
                    logger.info("Instance $instanceId COMPLETED")
                }
                else -> {
                    instanceRepository.updateCurrentNodes(instance.documentId, allNextNodes).block()
                    rabbitMQPublisher.sendNodeExecute(instance.documentId, allNextNodes).block()
                    logger.info("Instance $instanceId advanced to: $allNextNodes")
                }
            }
        }.then()
    }
```

- [ ] **Step 3: 编译并运行全部 executor 测试确认无回归**

Run: `cd ./pulse-engine && ./gradlew :executor:test`
Expected: PASS（Task 1/2 新增测试 + 原有测试全部通过，编译通过证明 DI 注入正确）。

- [ ] **Step 4: 提交**

```bash
cd .
git add pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/InstanceConsumer.kt
git commit -m "feat: wire fork/join coordination into InstanceConsumer"
```

---

## Task 4: 简化 JoinHandler output + 更新测试

**Files:**
- Modify: `pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/handlers/JoinHandler.kt`
- Test: `pulse-engine/executor/src/test/kotlin/com/pulse/engine/executor/handlers/JoinHandlerTest.kt`

- [ ] **Step 1: 写失败的测试**

用以下内容替换 `JoinHandlerTest.kt`：

```kotlin
package com.pulse.engine.executor.handlers

import org.junit.jupiter.api.Test
import kotlin.test.*

class JoinHandlerTest {
    @Test
    fun `join returns strategy in output`() {
        val handler = JoinHandler()
        val result = handler.execute(mapOf("strategy" to "ANY"), mutableMapOf()).block()
        assertEquals("ANY", result!!.output["strategy"])
        assertFalse(result.suspend)
    }

    @Test
    fun `join defaults to ALL strategy`() {
        val handler = JoinHandler()
        val result = handler.execute(emptyMap(), mutableMapOf()).block()
        assertEquals("ALL", result!!.output["strategy"])
        assertFalse(result.suspend)
    }

    @Test
    fun `node type is join`() {
        assertEquals("join", JoinHandler().nodeType())
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

Run: `cd ./pulse-engine && ./gradlew :executor:test --tests "com.pulse.engine.executor.handlers.JoinHandlerTest"`
Expected: FAIL — `join defaults to ALL strategy` 断言失败（当前 output 是 `join_strategy` / `all_branches_complete`，没有 `strategy`）。

- [ ] **Step 3: 简化 JoinHandler**

用以下内容替换 `JoinHandler.kt`：

```kotlin
package com.pulse.engine.executor.handlers

import jakarta.inject.Singleton
import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import reactor.core.publisher.Mono

@Singleton
class JoinHandler : NodeHandler {
    override fun nodeType() = "join"

    override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
        val strategy = config["strategy"] as? String ?: "ALL"
        return Mono.just(NodeResult.success(output = mapOf("strategy" to strategy)))
    }
}
```

- [ ] **Step 4: 运行测试确认通过**

Run: `cd ./pulse-engine && ./gradlew :executor:test --tests "com.pulse.engine.executor.handlers.JoinHandlerTest"`
Expected: PASS（3 个测试）。

- [ ] **Step 5: 提交**

```bash
cd .
git add pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/handlers/JoinHandler.kt \
        pulse-engine/executor/src/test/kotlin/com/pulse/engine/executor/handlers/JoinHandlerTest.kt
git commit -m "refactor: simplify JoinHandler output to strategy"
```

---

## 收尾验证

- [ ] 运行全部引擎测试：`cd ./pulse-engine && ./gradlew test`，确认 26 + 新增测试全部通过。

## 说明

- **集成测试覆盖**：设计文档 5 节的 `ParallelJoinIntegrationTest`（DB 级端到端）暂不单独建——现有测试 harness 无 Strapi schema 种子，且无 mock 框架。fork/join 的端到端行为已由 `ForkJoinCoordinatorTest`（ALL/ANY/N 多到达序列）+ `WorkflowEngineTest`（fan-out）在逻辑层覆盖；真实 DB 下的端到端验证并入 P1 #3（Strapi 生命周期触发实测，走真实 processStep + 真实 DB）。
- **并行执行模型**：分支不并发跑，仍在单次 `processStep` 循环里顺序执行（逻辑 fan-out）。ANY/N 的「胜出分支」是循环顺序决定的（确定性），非墙钟竞速。
- **补偿范围**：P1 下被取消分支的在途节点尚未执行，`compensate()` 是 no-op；钩子已通过 `WorkflowEngine.compensateNode` 接入，为 P2 的「回滚已执行分支」铺路。
- **分支数**：从 join 节点的入边数量推导，不依赖编辑器手配数字。
- **崩溃恢复**：`_join_arrivals` / `_join_fired` 存于实例 context，随 `updateContext` 持久化，崩溃后可续算。
