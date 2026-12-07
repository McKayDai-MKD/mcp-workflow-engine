# Pulse 工作流引擎 — 类设计图

> 依据当前 `codes/pulse-engine/` 实际源码（core / executor / eventbus / mcp-client / mcp-server）梳理。

```mermaid
classDiagram
    %% ================= 数据模型 core/model =================
    class WorkflowDefinition {
        +String documentId
        +String name
        +String key
        +Boolean enabled
        +Int version
        +List~NodeConfig~ nodes
        +List~EdgeConfig~ edges
        +TriggerConfig triggerConfig
    }
    class WorkflowInstance {
        +String documentId
        +String workflowId
        +Int workflowVersion
        +InstanceStatus status
        +List~String~ currentNodeIds
        +Map~String,Any~ context
        +Int lockVersion
    }
    class InstanceStatus {
        <<enumeration>>
        CREATED
        RUNNING
        SUSPENDED
        COMPLETED
        FAILED
        CANCELLED
    }
    class NodeConfig {
        +String id
        +String type
        +String label
        +NodePosition position
        +Map~String,Any~ config
    }
    class NodePosition
    class EdgeConfig {
        +String id
        +String source
        +String target
        +String condition
    }
    class TriggerConfig {
        +String type
        +String event
    }
    class NodeResult {
        +String status
        +String output
        +Map~String,Any~ data
    }
    class EngineConfig
    class EventBusConfig
    class ExecutorConfig

    %% ================= SPI core/spi =================
    class NodeHandler {
        <<interface>>
        +nodeType() String
        +execute(config, context) Mono~NodeResult~
        +compensate(config, context) Mono~Void~
    }

    %% ================= 执行器核心 executor =================
    class InstanceConsumer {
        +handleInstanceStart(instanceId)
        +handleNodeExecute(instanceId, nodeIds)
        +handleInstanceResume(instanceId, input)
        -processStep(instanceId)
    }
    class WorkflowEngine {
        +executeNode(...)
        +findNextNodes(...)
        +getStartNode(...)
        +compensateNode(...)
    }
    class NodeDispatcher {
        +register(handler)
        +getHandler(nodeType) NodeHandler
        +getRegisteredTypes()
    }
    class ForkJoinCoordinator {
        +onArrival(...)
    }
    class SubWorkflowCoordinator
    class ExecutionRecorder {
        +findCompleted(instanceId, nodeId)
        +record(...)
    }
    class InstanceRepository
    class DefinitionRepository
    class HeartbeatScheduler
    class RabbitMQConsumerBootstrap
    class RabbitMQPublisher
    class ExecutorBootstrap
    class LLMClient {
        <<interface>>
        +complete(systemPrompt, userPrompt) Mono~String~
    }
    class AnthropicLLMClient

    %% ================= 节点处理器 executor/handlers =================
    class StartHandler
    class EndHandler
    class ConditionHandler
    class ParallelHandler
    class JoinHandler
    class UserTaskHandler
    class TimerHandler
    class WaitEventHandler
    class ContentTransformHandler
    class SubWorkflowHandler
    class StrapiEntityHandler
    class NotificationHandler
    class WebhookHandler
    class MCPToolHandler
    class AITaskHandler
    class AIClassifyHandler
    class AITranslateHandler
    class AIContentGenerateHandler
    class AIHandlerSupport {
        <<object>>
    }
    class TemplateInterpolator {
        <<object>>
    }

    %% ================= 事件总线 eventbus =================
    class EventTrigger {
        +trigger(eventType, payload)
    }
    class EventMatcher {
        +matches(...)
    }
    class InstanceCreator {
        +createInstance(...)
    }
    class WaitingInstanceResumer
    class CronScheduler
    class CronExpression
    class WebhookController
    class StrapiLifecycleConsumer
    class EventBusBootstrap

    %% ================= MCP =================
    class MCPClientManager {
        +registerServer(config)
        +listTools(serverName)
        +callTool(serverName, tool, args)
    }
    class McpClientFactory {
        +createSyncClient(config)
    }
    class MCPServerConfig
    class MCPTool
    class McpServerMain {
        +main()
    }
    class PulseRepository {
        +listWorkflows()
        +getWorkflow()
        +createWorkflow()
        +triggerWorkflow()
        +getInstance()
        +listExecutions()
    }
    class PulseTrigger {
        +triggerWorkflow(workflowKey, input)
        +resumeInstance(instanceId, input)
    }

    %% ================= 继承/实现 =================
    NodeHandler <|-- StartHandler
    NodeHandler <|-- EndHandler
    NodeHandler <|-- ConditionHandler
    NodeHandler <|-- ParallelHandler
    NodeHandler <|-- JoinHandler
    NodeHandler <|-- UserTaskHandler
    NodeHandler <|-- TimerHandler
    NodeHandler <|-- WaitEventHandler
    NodeHandler <|-- ContentTransformHandler
    NodeHandler <|-- SubWorkflowHandler
    NodeHandler <|-- StrapiEntityHandler
    NodeHandler <|-- NotificationHandler
    NodeHandler <|-- WebhookHandler
    NodeHandler <|-- MCPToolHandler
    NodeHandler <|-- AITaskHandler
    NodeHandler <|-- AIClassifyHandler
    NodeHandler <|-- AITranslateHandler
    NodeHandler <|-- AIContentGenerateHandler

    LLMClient <|-- AnthropicLLMClient
    AITaskHandler --> LLMClient
    AIClassifyHandler --> LLMClient
    AITranslateHandler --> LLMClient
    AIContentGenerateHandler --> LLMClient
    AITaskHandler --> AIHandlerSupport
    AIClassifyHandler --> AIHandlerSupport
    AITranslateHandler --> AIHandlerSupport
    AIContentGenerateHandler --> AIHandlerSupport
    NotificationHandler --> TemplateInterpolator
    WebhookHandler --> TemplateInterpolator

    %% ================= 执行器依赖 =================
    InstanceConsumer --> WorkflowEngine
    InstanceConsumer --> InstanceRepository
    InstanceConsumer --> DefinitionRepository
    InstanceConsumer --> ExecutionRecorder
    InstanceConsumer --> RabbitMQPublisher
    InstanceConsumer --> ForkJoinCoordinator
    InstanceConsumer --> SubWorkflowCoordinator
    WorkflowEngine --> NodeDispatcher
    NodeDispatcher o-- NodeHandler
    SubWorkflowCoordinator --> DefinitionRepository
    SubWorkflowCoordinator --> InstanceRepository
    SubWorkflowCoordinator --> RabbitMQPublisher
    HeartbeatScheduler --> InstanceRepository
    RabbitMQConsumerBootstrap --> InstanceConsumer
    ExecutorBootstrap --> NodeDispatcher
    ExecutorBootstrap --> WorkflowEngine
    ExecutorBootstrap --> InstanceConsumer
    InstanceRepository --> WorkflowInstance
    DefinitionRepository --> WorkflowDefinition

    %% ================= 事件总线依赖 =================
    EventTrigger --> EventMatcher
    EventTrigger --> InstanceCreator
    EventTrigger --> DefinitionRepository
    EventTrigger --> RabbitMQPublisher
    EventTrigger --> WaitingInstanceResumer
    WebhookController --> EventTrigger
    StrapiLifecycleConsumer --> EventTrigger
    CronScheduler --> DefinitionRepository
    CronScheduler --> InstanceCreator
    CronScheduler --> RabbitMQPublisher
    CronScheduler --> CronExpression
    WaitingInstanceResumer --> RabbitMQPublisher
    InstanceCreator --> WorkflowInstance

    %% ================= MCP 依赖 =================
    MCPClientManager --> McpClientFactory
    McpClientFactory --> MCPServerConfig
    McpServerMain --> PulseRepository
    McpServerMain --> PulseTrigger
    PulseTrigger --> PulseRepository
```

> 图例：`<|--` 实现接口；`-->` 构造注入依赖；`o--` 聚合（NodeDispatcher 持有多个 NodeHandler）。
> 注：eventbus 与 executor 各有一份 `DefinitionRepository`/`RabbitMQPublisher`（同名不同包，逻辑相似但职责不同）。
> 注：所有 `*Repository`/`InstanceCreator`/`WaitingInstanceResumer` 直连共享 PostgreSQL（R2DBC，executor/eventbus）或 JDBC（mcp-server `PulseRepository`）；`PulseTrigger` 与各 `RabbitMQPublisher` 直发 RabbitMQ（AMQP）。
