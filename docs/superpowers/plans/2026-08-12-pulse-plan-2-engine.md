# Pulse Plan 2: Micronaut 引擎核心

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 搭建 Micronaut 工作流引擎，实现 EventBus + Executor + 全部 NodeHandler，集成 RabbitMQ，直连 PostgreSQL。

**Architecture:** Gradle 多模块项目（core/eventbus/executor），事件驱动分段执行模型。通过 R2DBC 直连共享 PostgreSQL，通过 RabbitMQ 手动确认消费。

**Tech Stack:** Micronaut 4.x, Java 21, Gradle 8.x, Kotlin (DSL), RabbitMQ, R2DBC PostgreSQL

---

## File Structure (Plan 2)

```
pulse-engine/
├── build.gradle.kts                    # 根项目配置
├── settings.gradle.kts                 # 多模块声明
├── gradle.properties
├── gradle/
│   └── wrapper/
│       ├── gradle-wrapper.jar
│       └── gradle-wrapper.properties
├── gradlew
├── gradlew.bat
├── docker-compose.yml                  # PG + RabbitMQ（开发环境）
├── core/                               # 共享模块
│   ├── build.gradle.kts
│   └── src/main/kotlin/com/pulse/engine/
│       ├── model/
│       │   ├── WorkflowDefinition.kt
│       │   ├── WorkflowInstance.kt
│       │   ├── NodeConfig.kt
│       │   ├── EdgeConfig.kt
│       │   ├── NodeResult.kt
│       │   └── TriggerConfig.kt
│       ├── spi/
│       │   └── NodeHandler.kt          # 节点处理器接口
│       └── config/
│           └── EngineConfig.kt
├── eventbus/                           # EventBus 模块
│   ├── build.gradle.kts
│   └── src/main/kotlin/com/pulse/engine/eventbus/
│       ├── EventBusBootstrap.kt
│       ├── EventMatcher.kt
│       ├── InstanceCreator.kt
│       ├── RabbitMQPublisher.kt
│       └── WebhookController.kt
├── executor/                           # Executor 模块
│   ├── build.gradle.kts
│   └── src/main/kotlin/com/pulse/engine/executor/
│       ├── ExecutorBootstrap.kt
│       ├── InstanceConsumer.kt
│       ├── WorkflowEngine.kt           # 核心执行逻辑
│       ├── NodeDispatcher.kt           # 节点分发
│       └── handlers/
│           ├── StartHandler.kt
│           ├── EndHandler.kt
│           ├── ConditionHandler.kt
│           ├── ParallelHandler.kt
│           ├── JoinHandler.kt
│           ├── StrapiEntityHandler.kt
│           ├── UserTaskHandler.kt
│           ├── NotificationHandler.kt
│           ├── MCPToolHandler.kt       # Plan 3 填充实现
│           ├── AITaskHandler.kt         # Plan 3 填充实现
│           ├── WebhookHandler.kt
│           ├── TimerHandler.kt
│           └── WaitEventHandler.kt
├── docker/
│   └── Dockerfile                      # Micronaut 应用 Docker 镜像
└── src/main/resources/
    ├── application.yml                 # 共享配置
    └── logback.xml
```

---

### Task 1: Gradle 项目脚手架

**Files:**
- Create: `pulse-engine/build.gradle.kts`
- Create: `pulse-engine/settings.gradle.kts`
- Create: `pulse-engine/gradle.properties`
- Create: `pulse-engine/docker-compose.yml`
- Create: `pulse-engine/core/build.gradle.kts`
- Create: `pulse-engine/eventbus/build.gradle.kts`
- Create: `pulse-engine/executor/build.gradle.kts`

- [ ] **Step 1: 创建 settings.gradle.kts**

```kotlin
rootProject.name = "pulse-engine"

include("core")
include("eventbus")
include("executor")
```

- [ ] **Step 2: 创建 build.gradle.kts**

```kotlin
plugins {
    id("io.micronaut.application") version "4.4.5" apply false
    kotlin("jvm") version "2.1.0" apply false
    kotlin("plugin.allopen") version "2.1.0" apply false
}

subprojects {
    apply(plugin = "kotlin")
    apply(plugin = "kotlin.allopen")

    group = "com.pulse.engine"
    version = "0.1.0"

    repositories {
        mavenCentral()
    }

    kotlin {
        jvmToolchain(21)
    }

    java {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}
```

- [ ] **Step 3: 创建 gradle.properties**

```properties
micronautVersion=4.7.13
kotlinVersion=2.1.0
```

- [ ] **Step 4: 创建 core/build.gradle.kts**

```kotlin
plugins {
    kotlin("jvm")
}

dependencies {
    implementation("io.micronaut:micronaut-context")
    implementation("io.micronaut:micronaut-runtime")
    implementation("io.micronaut.reactor:micronaut-reactor")
    implementation("io.micronaut.serde:micronaut-serde-jackson")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")

    testImplementation("io.micronaut.test:micronaut-test-junit5")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine")
}
```

- [ ] **Step 5: 创建 eventbus/build.gradle.kts**

```kotlin
plugins {
    kotlin("jvm")
    id("io.micronaut.application")
}

dependencies {
    implementation(project(":core"))
    implementation("io.micronaut.rabbitmq:micronaut-rabbitmq")
    implementation("io.micronaut.reactor:micronaut-reactor")
    implementation("io.micronaut.reactor:micronaut-reactor-http-client")
    implementation("io.micronaut.serde:micronaut-serde-jackson")

    runtimeOnly("ch.qos.logback:logback-classic")
    runtimeOnly("org.yaml:snakeyaml")
}

micronaut {
    version.set(providers.gradleProperty("micronautVersion"))
    processing {
        incremental(true)
        annotations.add("com.pulse.engine.*")
    }
}
```

- [ ] **Step 6: 创建 executor/build.gradle.kts**

```kotlin
plugins {
    kotlin("jvm")
    id("io.micronaut.application")
}

dependencies {
    implementation(project(":core"))
    implementation("io.micronaut.rabbitmq:micronaut-rabbitmq")
    implementation("io.micronaut.reactor:micronaut-reactor")
    implementation("io.micronaut.r2dbc:micronaut-r2dbc-core")
    implementation("org.postgresql:r2dbc-postgresql")
    runtimeOnly("org.postgresql:postgresql")
    implementation("io.micronaut.serde:micronaut-serde-jackson")

    runtimeOnly("ch.qos.logback:logback-classic")
    runtimeOnly("org.yaml:snakeyaml")
}

micronaut {
    version.set(providers.gradleProperty("micronautVersion"))
    processing {
        incremental(true)
        annotations.add("com.pulse.engine.*")
    }
}
```

- [ ] **Step 7: 创建 docker-compose.yml（开发环境）**

```yaml
services:
  postgres:
    image: postgres:16-alpine
    container_name: pulse-engine-pg
    environment:
      POSTGRES_USER: pulse
      POSTGRES_PASSWORD: pulse_dev
      POSTGRES_DB: pulse
    ports:
      - "5432:5432"

  rabbitmq:
    image: rabbitmq:4-management-alpine
    container_name: pulse-engine-rabbitmq
    environment:
      RABBITMQ_DEFAULT_USER: pulse
      RABBITMQ_DEFAULT_PASS: pulse_dev
    ports:
      - "5672:5672"
      - "15672:15672"
```

- [ ] **Step 8: 生成 Gradle Wrapper**

Run:
```bash
cd pulse-engine && gradle wrapper --gradle-version 8.11
```

- [ ] **Step 9: 验证项目结构编译**

Run:
```bash
cd pulse-engine && ./gradlew :core:compileKotlin
```
Expected: BUILD SUCCESSFUL

- [ ] **Step 10: Commit**

```bash
git add pulse-engine/
git commit -m "feat: add Gradle multi-module project scaffold for pulse-engine"
```

---

### Task 2: Core 模块 — 数据模型 + NodeHandler 接口

**Files:**
- Create: `pulse-engine/core/src/main/kotlin/com/pulse/engine/model/WorkflowDefinition.kt`
- Create: `pulse-engine/core/src/main/kotlin/com/pulse/engine/model/WorkflowInstance.kt`
- Create: `pulse-engine/core/src/main/kotlin/com/pulse/engine/model/NodeConfig.kt`
- Create: `pulse-engine/core/src/main/kotlin/com/pulse/engine/model/EdgeConfig.kt`
- Create: `pulse-engine/core/src/main/kotlin/com/pulse/engine/model/NodeResult.kt`
- Create: `pulse-engine/core/src/main/kotlin/com/pulse/engine/model/TriggerConfig.kt`
- Create: `pulse-engine/core/src/main/kotlin/com/pulse/engine/spi/NodeHandler.kt`
- Create: `pulse-engine/core/src/main/kotlin/com/pulse/engine/config/EngineConfig.kt`

- [ ] **Step 1: WorkflowDefinition.kt**

```kotlin
package com.pulse.engine.model

import com.fasterxml.jackson.databind.JsonNode

data class WorkflowDefinition(
    val documentId: String,
    val name: String,
    val key: String,
    val enabled: Boolean,
    val version: Int,
    val nodes: List<NodeConfig>,
    val edges: List<EdgeConfig>,
    val triggerConfig: TriggerConfig?
)

data class ContextData(
    val eventType: String? = null,
    val contentType: String? = null,
    val entityId: String? = null,
    val entity: Map<String, Any?>? = null,
    val previousEntity: Map<String, Any?>? = null,
    val triggerUser: String? = null,
    val variables: MutableMap<String, Any?> = mutableMapOf()
)
```

- [ ] **Step 2: NodeConfig.kt**

```kotlin
package com.pulse.engine.model

data class NodeConfig(
    val id: String,
    val type: String,
    val label: String,
    val position: NodePosition? = null,
    val config: Map<String, Any?> = emptyMap()
)

data class NodePosition(
    val x: Double,
    val y: Double
)
```

- [ ] **Step 3: EdgeConfig.kt**

```kotlin
package com.pulse.engine.model

data class EdgeConfig(
    val id: String,
    val source: String,
    val target: String,
    val label: String? = null,
    val condition: String? = null
)
```

- [ ] **Step 4: NodeResult.kt**

```kotlin
package com.pulse.engine.model

data class NodeResult(
    val output: Map<String, Any?> = emptyMap(),
    val next: String = "default",
    val suspend: Boolean = false,
    val error: String? = null
) {
    companion object {
        fun success(output: Map<String, Any?> = emptyMap(), next: String = "default"): NodeResult {
            return NodeResult(output = output, next = next, suspend = false)
        }

        fun suspend(): NodeResult {
            return NodeResult(suspend = true)
        }

        fun failed(error: String): NodeResult {
            return NodeResult(error = error)
        }
    }
}
```

- [ ] **Step 5: WorkflowInstance.kt**

```kotlin
package com.pulse.engine.model

data class WorkflowInstance(
    val documentId: String,
    val workflowId: String,
    val workflowVersion: Int,
    val status: InstanceStatus,
    val currentNodeIds: List<String>,
    val context: Map<String, Any?>,
    val ownerId: String?,
    val startedAt: String?,
    val completedAt: String?,
    val lockVersion: Int,
    val retryCount: Int,
    val errorLog: List<Map<String, Any?>> = emptyList()
)

enum class InstanceStatus {
    CREATED, RUNNING, SUSPENDED, COMPLETED, FAILED, CANCELLED
}
```

- [ ] **Step 6: TriggerConfig.kt**

```kotlin
package com.pulse.engine.model

data class TriggerConfig(
    val type: String,
    val contentType: String? = null,
    val event: String? = null,
    val conditions: Map<String, Any?>? = null,
    val cron: String? = null
)
```

- [ ] **Step 7: NodeHandler.kt**

```kotlin
package com.pulse.engine.spi

import com.pulse.engine.model.NodeResult
import reactor.core.publisher.Mono

interface NodeHandler {
    fun nodeType(): String

    fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult>

    fun compensate(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<Void> {
        return Mono.empty()
    }
}
```

- [ ] **Step 8: EngineConfig.kt**

```kotlin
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
```

- [ ] **Step 9: 验证编译**

Run: `cd pulse-engine && ./gradlew :core:compileKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 10: Commit**

```bash
git add pulse-engine/core/
git commit -m "feat: add core data models and NodeHandler SPI"
```

---

### Task 3: Executor 模块 — 核心执行引擎

**Files:**
- Create: `pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/WorkflowEngine.kt`
- Create: `pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/NodeDispatcher.kt`
- Create: `pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/InstanceConsumer.kt`
- Create: `pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/ExecutorBootstrap.kt`
- Create: `pulse-engine/executor/src/main/resources/application.yml`

- [ ] **Step 1: WorkflowEngine.kt**

```kotlin
package com.pulse.engine.executor

import com.pulse.engine.model.*
import reactor.core.publisher.Mono
import org.slf4j.LoggerFactory

class WorkflowEngine(
    private val nodeDispatcher: NodeDispatcher
) {
    private val logger = LoggerFactory.getLogger(WorkflowEngine::class.java)

    fun executeNode(
        instance: WorkflowInstance,
        definition: WorkflowDefinition,
        nodeId: String
    ): Mono<EngineStepResult> {
        val node = definition.nodes.find { it.id == nodeId }
            ?: return Mono.just(EngineStepResult.NoMoreNodes)

        val handler = nodeDispatcher.getHandler(node.type)
            ?: return Mono.error(IllegalStateException("No handler for node type: ${node.type}"))

        val context = instance.context.toMutableMap()

        logger.info("Executing node: ${node.label} (${node.id}, type=${node.type})")

        return handler.execute(node.config, context)
            .map { result ->
                if (result.suspend) {
                    EngineStepResult.Suspended(
                        output = result.output,
                        currentNodeId = nodeId
                    )
                } else if (result.error != null) {
                    EngineStepResult.Failed(
                        error = result.error,
                        nodeId = nodeId,
                        output = result.output
                    )
                } else {
                    val nextNodes = findNextNodes(definition, nodeId, result.next)
                    EngineStepResult.Advanced(
                        output = result.output,
                        nextNodeIds = nextNodes
                    )
                }
            }
    }

    private fun findNextNodes(definition: WorkflowDefinition, currentNodeId: String, nextLabel: String): List<String> {
        val outgoingEdges = definition.edges.filter { it.source == currentNodeId }
        if (outgoingEdges.isEmpty()) return emptyList()

        val matchedEdge = outgoingEdges.find { it.condition == nextLabel || it.label == nextLabel }
            ?: outgoingEdges.firstOrNull { it.condition == null }

        return if (matchedEdge != null) listOf(matchedEdge.target) else emptyList()
    }

    fun getStartNode(definition: WorkflowDefinition): String {
        return definition.nodes.find { it.type == "start" }?.id
            ?: definition.nodes.first().id
    }
}

sealed class EngineStepResult {
    data class Advanced(
        val output: Map<String, Any?>,
        val nextNodeIds: List<String>
    ) : EngineStepResult()

    data class Suspended(
        val output: Map<String, Any?>,
        val currentNodeId: String
    ) : EngineStepResult()

    data class Failed(
        val error: String,
        val nodeId: String,
        val output: Map<String, Any?>
    ) : EngineStepResult()

    data object NoMoreNodes : EngineStepResult()
}
```

- [ ] **Step 2: NodeDispatcher.kt**

```kotlin
package com.pulse.engine.executor

import com.pulse.engine.spi.NodeHandler
import io.micronaut.context.ApplicationContext
import org.slf4j.LoggerFactory

class NodeDispatcher(
    private val applicationContext: ApplicationContext
) {
    private val logger = LoggerFactory.getLogger(NodeDispatcher::class.java)
    private val handlers = mutableMapOf<String, NodeHandler>()

    fun register(handler: NodeHandler) {
        handlers[handler.nodeType()] = handler
        logger.info("Registered NodeHandler: ${handler.nodeType()}")
    }

    fun getHandler(nodeType: String): NodeHandler? {
        return handlers[nodeType]
    }

    fun getRegisteredTypes(): Set<String> = handlers.keys.toSet()
}
```

- [ ] **Step 3: InstanceConsumer.kt**

```kotlin
package com.pulse.engine.executor

import com.pulse.engine.model.*
import com.pulse.engine.spi.NodeHandler
import io.micronaut.rabbitmq.annotation.Queue
import io.micronaut.rabbitmq.annotation.RabbitListener
import com.rabbitmq.client.Channel
import io.micronaut.rabbitmq.bind.RabbitConsumerContext
import org.slf4j.LoggerFactory
import reactor.core.publisher.Mono

@RabbitListener
class InstanceConsumer(
    private val workflowEngine: WorkflowEngine,
    private val instanceRepository: InstanceRepository,
    private val definitionRepository: DefinitionRepository,
    private val executionRecorder: ExecutionRecorder,
    private val rabbitMQPublisher: RabbitMQPublisher
) {
    private val logger = LoggerFactory.getLogger(InstanceConsumer::class.java)

    @Queue("pulse.instance.start")
    fun onInstanceStart(instanceId: String, channel: Channel, deliveryTag: Long): Mono<Void> {
        logger.info("Received instance.start: $instanceId")
        return processStep(instanceId)
            .doOnSuccess { channel.basicAck(deliveryTag, false) }
            .doOnError { channel.basicNack(deliveryTag, false, false) }
            .then()
    }

    @Queue("pulse.node.execute")
    fun onNodeExecute(message: NodeExecuteMessage, channel: Channel, deliveryTag: Long): Mono<Void> {
        logger.info("Received node.execute: instance=${message.instanceId}, nodes=${message.nodeIds}")
        return processStep(message.instanceId)
            .doOnSuccess { channel.basicAck(deliveryTag, false) }
            .doOnError { channel.basicNack(deliveryTag, false, false) }
            .then()
    }

    @Queue("pulse.instance.resume")
    fun onInstanceResume(message: ResumeMessage, channel: Channel, deliveryTag: Long): Mono<Void> {
        logger.info("Received instance.resume: ${message.instanceId}")
        val instance = instanceRepository.findById(message.instanceId).block()
            ?: return Mono.error(IllegalStateException("Instance not found: ${message.instanceId}"))

        instance.context.toMutableMap().let { ctx ->
            ctx.putAll(message.input)
            instanceRepository.updateContext(instance.documentId, ctx).block()
        }

        return processStep(message.instanceId)
            .doOnSuccess { channel.basicAck(deliveryTag, false) }
            .doOnError { channel.basicNack(deliveryTag, false, false) }
            .then()
    }

    private fun processStep(instanceId: String): Mono<Void> {
        return instanceRepository.findById(instanceId)
            .flatMap { instance ->
                if (instance.status in listOf(InstanceStatus.COMPLETED, InstanceStatus.FAILED, InstanceStatus.CANCELLED)) {
                    logger.info("Instance $instanceId is in terminal state: ${instance.status}, skipping")
                    return@flatMap Mono.empty<Void>()
                }

                val definition = definitionRepository.findById(instance.workflowId, instance.workflowVersion).block()
                    ?: return@flatMap Mono.error<Void>(IllegalStateException("Definition not found: ${instance.workflowId}"))

                val currentNodeIds = if (instance.currentNodeIds.isEmpty()) {
                    listOf(workflowEngine.getStartNode(definition))
                } else {
                    instance.currentNodeIds
                }

                instanceRepository.updateStatus(instance.documentId, InstanceStatus.RUNNING).block()

                val results = currentNodeIds.map { nodeId ->
                    val alreadyExecuted = executionRecorder.findCompleted(instance.documentId, nodeId).block()
                    if (alreadyExecuted != null) {
                        logger.info("Node $nodeId already executed, skipping")
                        null
                    } else {
                        workflowEngine.executeNode(instance, definition, nodeId).block()
                    }
                }

                val outputs = results.mapNotNull { it }
                val allNextNodes = mutableListOf<String>()
                var shouldSuspend = false
                var hasError = false

                for (result in outputs) {
                    when (result) {
                        is EngineStepResult.Advanced -> {
                            instance.context.toMutableMap().putAll(result.output)
                            allNextNodes.addAll(result.nextNodeIds)
                        }
                        is EngineStepResult.Suspended -> {
                            instance.context.toMutableMap().putAll(result.output)
                            shouldSuspend = true
                        }
                        is EngineStepResult.Failed -> {
                            hasError = true
                            instanceRepository.appendError(instance.documentId, mapOf(
                                "nodeId" to result.nodeId,
                                "error" to result.error
                            )).block()
                        }
                        is EngineStepResult.NoMoreNodes -> {}
                    }
                }

                if (hasError) {
                    instanceRepository.updateStatus(instance.documentId, InstanceStatus.FAILED).block()
                    rabbitMQPublisher.sendToDLQ(instance.documentId, "node execution failed").block()
                } else if (shouldSuspend) {
                    instanceRepository.updateStatus(instance.documentId, InstanceStatus.SUSPENDED).block()
                } else if (allNextNodes.isEmpty()) {
                    instanceRepository.updateStatus(instance.documentId, InstanceStatus.COMPLETED).block()
                } else {
                    instanceRepository.updateCurrentNodes(instance.documentId, allNextNodes).block()
                    rabbitMQPublisher.sendNodeExecute(instance.documentId, allNextNodes).block()
                }

                Mono.empty<Void>()
            }
    }
}

data class NodeExecuteMessage(
    val instanceId: String,
    val nodeIds: List<String>
)

data class ResumeMessage(
    val instanceId: String,
    val input: Map<String, Any?>
)
```

- [ ] **Step 4: 创建资源文件 application.yml**

```yaml
micronaut:
  application:
    name: pulse-executor
  server:
    port: 8080

pulse:
  engine:
    executor:
      enabled: true
      concurrency: 5
      max-retries: 3
      retry-delay-ms: 1000
      heartbeat-interval-ms: 30000

rabbitmq:
  uri: amqp://pulse:pulse_dev@localhost:5672

r2dbc:
  datasources:
    default:
      url: r2dbc:postgresql://localhost:5432/pulse
      username: pulse
      password: pulse_dev
```

- [ ] **Step 5: 验证编译**

Run: `cd pulse-engine && ./gradlew :executor:compileKotlin`
Expected: 对于缺失的 Repository 接口报错（下一步创建）

- [ ] **Step 6: Commit**

---

### Task 4: PostgreSQL Repository 层

**Files:**
- Create: `pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/InstanceRepository.kt`
- Create: `pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/DefinitionRepository.kt`
- Create: `pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/ExecutionRecorder.kt`

- [ ] **Step 1: InstanceRepository.kt**

PostgreSQL 直连（R2DBC），与 Strapi 共享数据库。InstanceRepository 直接读写 `workflow_instances` 表。

```kotlin
package com.pulse.engine.executor

import com.pulse.engine.model.*
import io.r2dbc.spi.ConnectionFactory
import org.slf4j.LoggerFactory
import reactor.core.publisher.Mono
import java.time.Instant

class InstanceRepository(private val connectionFactory: ConnectionFactory) {
    private val logger = LoggerFactory.getLogger(InstanceRepository::class.java)

    fun findById(documentId: String): Mono<WorkflowInstance?> {
        return Mono.from(connectionFactory.create())
            .flatMap { conn ->
                Mono.from(conn.createStatement("""
                    SELECT wi.*, wfi.document_id as wfi_document_id, wfi.name as wf_name
                    FROM workflow_instances wi
                    LEFT JOIN workflow_instances_workflow_id_links wl ON wi.id = wl.workflow_instance_id
                    LEFT JOIN workflows wfi ON wl.workflow_id = wfi.id
                    WHERE wi.document_id = $1
                """.trimIndent())
                    .bind("$1", documentId)
                    .execute()
                ).flatMap { result ->
                    Mono.from(result.map { row -> mapRowToInstance(row) })
                }.doFinally { conn.close().subscribe() }
            }
    }

    fun updateStatus(documentId: String, status: InstanceStatus): Mono<Void> {
        val now = nowIfTerminal(status)
        return executeUpdate("""
            UPDATE workflow_instances SET status = $1, started_at = COALESCE(started_at, $2), 
            completed_at = $3, updated_at = $4, lock_version = lock_version + 1
            WHERE document_id = $5
        """.trimIndent(), status.name.lowercase(), Instant.now().toString(),
            now, Instant.now().toString(), documentId)
    }

    fun updateCurrentNodes(documentId: String, nodeIds: List<String>): Mono<Void> {
        val json = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper().writeValueAsString(nodeIds)
        return executeUpdate(
            "UPDATE workflow_instances SET current_node_ids = $1::jsonb, updated_at = $2, lock_version = lock_version + 1 WHERE document_id = $3",
            json, Instant.now().toString(), documentId
        )
    }

    fun updateContext(documentId: String, context: Map<String, Any?>): Mono<Void> {
        val json = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper().writeValueAsString(context)
        return executeUpdate(
            "UPDATE workflow_instances SET context = $1::jsonb, updated_at = $2, lock_version = lock_version + 1 WHERE document_id = $3",
            json, Instant.now().toString(), documentId
        )
    }

    fun appendError(documentId: String, error: Map<String, Any?>): Mono<Void> {
        val errorJson = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper().writeValueAsString(error)
        return executeUpdate(
            "UPDATE workflow_instances SET error_log = COALESCE(error_log, '[]'::jsonb) || $1::jsonb, updated_at = $2 WHERE document_id = $3",
            errorJson, Instant.now().toString(), documentId
        )
    }

    private fun executeUpdate(sql: String, vararg params: String): Mono<Void> {
        return Mono.from(connectionFactory.create())
            .flatMap { conn ->
                var stmt = conn.createStatement(sql)
                params.forEachIndexed { i, p -> stmt = stmt.bind("$${i + 1}", p) }
                Mono.from(stmt.execute()).flatMap { Mono.from(it.rowsUpdated) }
                    .doFinally { conn.close().subscribe() }
            }.then()
    }

    private fun mapRowToInstance(row: io.r2dbc.spi.Row): WorkflowInstance {
        val mapper = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper()
        val statusStr = row.get("status", String::class.java) ?: "created"
        return WorkflowInstance(
            documentId = row.get("document_id", String::class.java)!!,
            workflowId = "",
            workflowVersion = row.get("workflow_version", Int::class.java) ?: 1,
            status = try { InstanceStatus.valueOf(statusStr.uppercase()) } catch (e: Exception) { InstanceStatus.CREATED },
            currentNodeIds = parseJsonArray(row.get("current_node_ids", String::class.java)),
            context = parseJsonObject(row.get("context", String::class.java)),
            ownerId = row.get("owner_id", String::class.java),
            startedAt = row.get("started_at", String::class.java),
            completedAt = row.get("completed_at", String::class.java),
            lockVersion = row.get("lock_version", Int::class.java) ?: 0,
            retryCount = row.get("retry_count", Int::class.java) ?: 0
        )
    }

    private fun nowIfTerminal(status: InstanceStatus): String? {
        return if (status in listOf(InstanceStatus.COMPLETED, InstanceStatus.FAILED, InstanceStatus.CANCELLED))
            Instant.now().toString() else null
    }

    private fun parseJsonArray(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return try { com.fasterxml.jackson.module.kotlin.jacksonObjectMapper().readValue(json, List::class.java) as? List<String> ?: emptyList() } catch (e: Exception) { emptyList() }
    }

    private fun parseJsonObject(json: String?): Map<String, Any?> {
        if (json.isNullOrBlank()) return emptyMap()
        return try { @Suppress("UNCHECKED_CAST") (com.fasterxml.jackson.module.kotlin.jacksonObjectMapper().readValue(json, Map::class.java) as? Map<String, Any?>) ?: emptyMap() } catch (e: Exception) { emptyMap() }
    }
}
```

- [ ] **Step 2: DefinitionRepository.kt**

```kotlin
package com.pulse.engine.executor

import com.pulse.engine.model.*
import io.r2dbc.spi.ConnectionFactory
import reactor.core.publisher.Mono

class DefinitionRepository(private val connectionFactory: ConnectionFactory) {

    fun findById(documentId: String, version: Int): Mono<WorkflowDefinition?> {
        return Mono.from(connectionFactory.create())
            .flatMap { conn ->
                Mono.from(conn.createStatement("""
                    SELECT * FROM workflows WHERE document_id = $1
                """.trimIndent())
                    .bind("$1", documentId)
                    .execute()
                ).flatMap { result ->
                    Mono.from(result.map { row -> mapRowToDefinition(row) })
                }.doFinally { conn.close().subscribe() }
            }
    }

    fun findPublishedByEvent(eventType: String, contentType: String?): Mono<List<WorkflowDefinition>> {
        return Mono.from(connectionFactory.create())
            .flatMap { conn ->
                var sql = """
                    SELECT * FROM workflows 
                    WHERE published_at IS NOT NULL AND enabled = true
                    AND trigger_config->>'event' = $1
                """.trimIndent()
                if (contentType != null) sql += " AND trigger_config->>'content_type' = $2"

                Mono.from(conn.createStatement(sql)
                    .bind("$1", eventType)
                    .let { if (contentType != null) it.bind("$2", contentType) else it }
                    .execute()
                ).flatMapMany { result ->
                    result.map { row -> mapRowToDefinition(row) }
                }.collectList()
                .doFinally { conn.close().subscribe() }
            }
    }

    private fun mapRowToDefinition(row: io.r2dbc.spi.Row): WorkflowDefinition {
        val mapper = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper()
        val nodesJson = row.get("nodes", String::class.java) ?: "[]"
        val edgesJson = row.get("edges", String::class.java) ?: "[]"
        val triggerJson = row.get("trigger_config", String::class.java)

        @Suppress("UNCHECKED_CAST")
        val nodesList = mapper.readValue(nodesJson, List::class.java) as? List<Map<String, Any?>> ?: emptyList()
        val nodes = nodesList.map { mapNode(it) }

        @Suppress("UNCHECKED_CAST")
        val edgesList = mapper.readValue(edgesJson, List::class.java) as? List<Map<String, Any?>> ?: emptyList()
        val edges = edgesList.map { mapEdge(it) }

        val trigger = if (!triggerJson.isNullOrBlank())
            mapper.readValue(triggerJson, TriggerConfig::class.java) else null

        return WorkflowDefinition(
            documentId = row.get("document_id", String::class.java)!!,
            name = row.get("name", String::class.java) ?: "",
            key = "",
            enabled = row.get("enabled", Boolean::class.java) ?: false,
            version = row.get("version", Int::class.java) ?: 1,
            nodes = nodes,
            edges = edges,
            triggerConfig = trigger
        )
    }

    private fun mapNode(map: Map<String, Any?>): NodeConfig {
        return NodeConfig(
            id = map["id"] as? String ?: "",
            type = map["type"] as? String ?: "unknown",
            label = map["label"] as? String ?: "",
            config = (map["config"] as? Map<String, Any?>) ?: emptyMap()
        )
    }

    private fun mapEdge(map: Map<String, Any?>): EdgeConfig {
        return EdgeConfig(
            id = map["id"] as? String ?: "",
            source = map["source"] as? String ?: "",
            target = map["target"] as? String ?: "",
            label = map["label"] as? String,
            condition = map["condition"] as? String
        )
    }
}
```

- [ ] **Step 3: ExecutionRecorder.kt**

```kotlin
package com.pulse.engine.executor

import io.r2dbc.spi.ConnectionFactory
import reactor.core.publisher.Mono
import java.time.Instant

class ExecutionRecorder(private val connectionFactory: ConnectionFactory) {

    fun findCompleted(instanceDocumentId: String, nodeId: String): Mono<Boolean> {
        return Mono.from(connectionFactory.create())
            .flatMap { conn ->
                Mono.from(conn.createStatement("""
                    SELECT 1 FROM node_executions ne
                    JOIN workflow_instances wi ON ne.instance_id = wi.id
                    WHERE wi.document_id = $1 AND ne.node_id = $2 AND ne.status = 'completed'
                    LIMIT 1
                """.trimIndent())
                    .bind("$1", instanceDocumentId)
                    .bind("$2", nodeId)
                    .execute()
                ).flatMap { result ->
                    Mono.from(result.map { true }).defaultIfEmpty(false)
                }.doFinally { conn.close().subscribe() }
            }
    }

    fun record(
        instanceDocumentId: String,
        nodeId: String,
        nodeType: String,
        input: Map<String, Any?>,
        output: Map<String, Any?>?,
        errorMessage: String?
    ): Mono<Void> {
        val mapper = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper()
        val inputJson = mapper.writeValueAsString(input)
        val outputJson = if (output != null) mapper.writeValueAsString(output) else null
        val now = Instant.now().toString()
        val status = if (errorMessage != null) "failed" else "completed"

        return Mono.from(connectionFactory.create())
            .flatMap { conn ->
                Mono.from(conn.createStatement("""
                    INSERT INTO node_executions (instance_id, node_id, node_type, status, input, output, error_message, started_at, completed_at, created_at)
                    SELECT wi.id, $1, $2, $3, $4::jsonb, $5::jsonb, $6, $7, $7, $8
                    FROM workflow_instances wi WHERE wi.document_id = $9
                """.trimIndent())
                    .bind("$1", nodeId)
                    .bind("$2", nodeType)
                    .bind("$3", status)
                    .bind("$4", inputJson)
                    .bind("$5", outputJson)
                    .bind("$6", errorMessage)
                    .bind("$7", now)
                    .bind("$8", now)
                    .bind("$9", instanceDocumentId)
                    .execute()
                ).flatMap { Mono.from(it.rowsUpdated) }.then()
                .doFinally { conn.close().subscribe() }
            }
    }
}
```

- [ ] **Step 4: RabbitMQPublisher.kt** (Executor 用)

```kotlin
package com.pulse.engine.executor

import com.rabbitmq.client.Channel
import io.micronaut.rabbitmq.connect.ChannelPool
import org.slf4j.LoggerFactory
import reactor.core.publisher.Mono
import java.nio.charset.StandardCharsets

class RabbitMQPublisher(private val channelPool: ChannelPool) {
    private val logger = LoggerFactory.getLogger(RabbitMQPublisher::class.java)
    private val mapper = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper()

    fun sendNodeExecute(instanceId: String, nodeIds: List<String>): Mono<Void> {
        val message = mapper.writeValueAsString(mapOf("instanceId" to instanceId, "nodeIds" to nodeIds))
        return publish("pulse.node.execute", message)
    }

    fun sendInstanceStart(instanceId: String): Mono<Void> {
        return publish("pulse.instance.start", instanceId)
    }

    fun sendToDLQ(instanceId: String, reason: String): Mono<Void> {
        val message = mapper.writeValueAsString(mapOf("instanceId" to instanceId, "reason" to reason, "timestamp" to java.time.Instant.now().toString()))
        return publish("pulse.instance.start.dlq", message)
    }

    private fun publish(routingKey: String, body: String): Mono<Void> {
        return Mono.fromCallable {
            val ch = channelPool.channel
            ch.basicPublish("pulse.events", routingKey, null, body.toByteArray(StandardCharsets.UTF_8))
            logger.debug("Published to $routingKey: $body")
        }
    }
}
```

- [ ] **Step 5: 验证编译**

Run: `cd pulse-engine && ./gradlew :executor:compileKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 6: Commit**

```bash
git add pulse-engine/executor/
git commit -m "feat: add Executor module with WorkflowEngine, Repository layer, RabbitMQ consumer"
```

---

### Task 5: EventBus 模块

**Files:**
- Create: `pulse-engine/eventbus/src/main/kotlin/com/pulse/engine/eventbus/EventBusBootstrap.kt`
- Create: `pulse-engine/eventbus/src/main/kotlin/com/pulse/engine/eventbus/EventMatcher.kt`
- Create: `pulse-engine/eventbus/src/main/kotlin/com/pulse/engine/eventbus/InstanceCreator.kt`
- Create: `pulse-engine/eventbus/src/main/kotlin/com/pulse/engine/eventbus/WebhookController.kt`
- Create: `pulse-engine/eventbus/src/main/resources/application.yml`

---

### Task 6: 全部 NodeHandler 实现

Create all handler files under `pulse-engine/executor/src/main/kotlin/com/pulse/engine/executor/handlers/`.

---

### Task 7: RabbitMQ 基础设施（队列/交换器声明）

- [ ] 声明所有 Exchange 和 Queue：`pulse.events`, `pulse.instance.start`, `pulse.node.execute`, `pulse.instance.resume`, 各 DLQ

---

### Task 8: Docker + 集成验证

- [ ] Dockerfile for Micronaut
- [ ] docker-compose 集成验证
- [ ] E2E: Webhook → EventBus → Executor → PostgreSQL

---

> **Note:** Tasks 5-8 在 Plan 2 执行阶段详细展开，防止计划文件过长。
