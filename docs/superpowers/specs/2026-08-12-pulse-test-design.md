# Pulse 测试设计文档

> 覆盖全部 38 个业务场景，分单元测试、集成测试、端到端测试三个层次。每个场景定义 Given/When/Then 和验收标准。

---

## 测试分层策略

| 层 | 覆盖对象 | 工具 | 速度 | 数量 |
|----|---------|------|------|------|
| **Unit** | NodeHandler、数据模型、适配器、Repository | JUnit 5 + MockK / Vitest | 快 (<1s) | 50+ |
| **Integration** | Engine + PostgreSQL + RabbitMQ、Strapi API、MCP Server | Testcontainers / Supertest | 中 (~30s) | 20+ |
| **E2E** | 完整链路：Strapi UI → EventBus → Executor → DB | Playwright / REST Assured | 慢 (>2min) | 10+ |

---

## 一、工作流执行核心 (S1-S9)

### S1: 线性顺序执行

**优先级**: P0 — 核心执行模型的最基本验证

```
Given: 工作流定义为 start → task_A → task_B → end
       task_A 处理器返回 { output: {a:1}, next: "default" }
       task_B 处理器返回 { output: {b:2}, next: "default" }
When:  实例被创建并启动执行
Then:
  - 实例状态依次经历: created → running → completed
  - node_executions 表中有 4 条记录 (start, task_A, task_B, end)
  - 最终 context 包含 task_A 和 task_B 的 output 合并结果 {a:1, b:2}
  - RabbitMQ 消息: instance.start(1条) + node.execute(3条, 每个自动节点一条)
```

**单元测试**: `WorkflowEngineTest.shouldExecuteLinearFlow()`
- Mock NodeDispatcher，注册 start/task_A/task_B/end 四个 handler
- 验证 executeNode() 返回 `EngineStepResult.Advanced` 且 nextNodeIds 正确

**集成测试**: `LinearExecutionIntegrationTest`
- 使用真实 PostgreSQL (Testcontainers)
- 通过 WorkflowEngine + InstanceRepository 执行完整流程
- 验证 node_executions 表记录数和 context 合并结果

---

### S2: 条件分支

**优先级**: P0

```
Given: 工作流定义为 start → condition → branch_A (score > 80) / branch_B (score <= 80) → end
       context.score = 85
When:  执行到 condition 节点
Then:
  - ConditionHandler 返回 next = "true"
  - findNextNodes 匹配 edge 的 condition="true" → 下一节点为 branch_A
  - branch_B 从未被执行
  - node_executions 中 branch_B 的记录不存在
```

**单元测试**: `ConditionHandlerTest`
- 测试 expression="context.score > 80" 且 context 中 score=85 → next="true"
- 测试 expression="context.score > 80" 且 context 中 score=50 → next="false"
- 测试 expression 引用不存在的变量 → NodeResult.failed

**集成测试**: `ConditionBranchIntegrationTest`
- 两个分支的工作流定义
- score=85 时验证走到了 branch_A
- score=50 时验证走到了 branch_B

---

### S3: 并行分支 + 汇聚 ALL

**优先级**: P0

```
Given: 工作流定义为 start → parallel → [branch_A, branch_B, branch_C] → join(ALL) → end
       branch_A/B/C 都是自动节点，执行时间可能不同
When:  执行到 parallel 节点
Then:
  - 三个分支的 node.execute 消息被分别发送
  - 三个分支并行执行（不是串行）
  - join 节点在第三个分支完成后才被触发
  - node_executions 中三个分支都有 completed 记录
  - 最终 context 包含所有分支的输出合并
```

**单元测试**: `JoinHandlerTest`
- 测试汇聚策略 ALL: 分支数 3，已完成 2 → suspend=true
- 测试汇聚策略 ALL: 分支数 3，已完成 3 → suspend=false, next="default"
- 测试汇聚策略 ANY: 分支数 3，已完成 1 → suspend=false
- 测试汇聚策略 N: N=2，已完成 2 → suspend=false

**集成测试**: `ParallelJoinIntegrationTest`
- 用 CountDownLatch 控制各分支完成时序
- 验证 join 节点仅在最后一个分支完成后执行
- 验证 context 合并正确

---

### S4: 并行 + 汇聚 ANY

**优先级**: P1

```
Given: 工作流定义为 start → parallel → [branch_A, branch_B, branch_C] → join(ANY) → end
When:  branch_B 最先完成
Then:
  - join 节点立即被触发，不需要等 branch_A 和 branch_C
  - 其余未完成的分支被取消
  - 最终状态为 completed
```

**单元测试**: `JoinHandlerTest` (同 S3，测试 ANY 策略)

---

### S5: 子流程调用

**优先级**: P1

```
Given: 父流程 parent_workflow, 子流程 child_workflow（独立定义）
       parent_workflow 中有 sub-workflow 节点，config.workflow_key = "child_workflow"
When:  执行到 sub-workflow 节点
Then:
  - 创建一条新的 WorkflowInstance（关联 child_workflow）
  - 父实例进入 suspended 状态，current_node_ids 停留在 sub-workflow 节点
  - 子实例正常执行直到完成
  - 子实例完成后，父实例被 resume，子流程的 output 合并到父 context
  - 父实例从 sub-workflow 节点的下一个节点继续
```

**集成测试**: `SubWorkflowIntegrationTest`
- 创建父子两个工作流定义
- 执行父流程
- 验证子实例被创建且完成
- 验证父实例在子完成后恢复

---

### S6: 人工审批暂停恢复

**优先级**: P0

```
Given: 工作流定义为 start → user_task (审批) → notify → end
       user_task 配置 actions=["通过","拒绝"], assignee_role="editor"
When:  执行到 user_task 节点
Then:
  - UserTaskHandler 返回 suspend=true
  - 实例状态变为 suspended
  - current_node_ids 包含 user_task 的 nodeId
  - 不发送 node.execute 消息
  - context 中有 task_status="pending_approval"

When:  审批人调用 POST /api/workflow-instances/{id}/resume
      body: { action: "通过", comment: "已审核" }
Then:
  - resume 数据合并到 context (action="通过", comment="已审核")
  - 实例状态变为 running
  - 下一节点(notify)被触发
  - 最终实例 completed
```

**单元测试**: `UserTaskHandlerTest`
- 验证 execute() 返回 suspend=true
- 验证 context 包含 task_status 和 assignee_role

**集成测试**: `UserTaskResumeIntegrationTest`
- 完整执行到 user_task → 验证 suspended
- 调用 resume → 验证 completed
- 验证 context 中审批结果正确

---

### S7: 等待外部事件

**优先级**: P1

```
Given: 工作流定义为 start → wait_event (等待 distribution.callback) → record → end
       wait_event 配置 event_type="distribution.callback", timeout_seconds=300
When:  执行到 wait_event 节点
Then:
  - WaitEventHandler 返回 suspend=true
  - 实例状态变为 suspended
  - context 中有 waiting_for_event="distribution.callback"
  - 向 RabbitMQ 延迟队列发送一条超时消息（TTL=300s）

When:  外部系统 POST /webhook/distribution.callback
      payload: { article_id: "123" }
Then:
  - EventBus 匹配到有实例在等待此事件
  - 实例被 resume，回调数据写入 context
  - record 节点被触发

当超时发生时:
Then:
  - 延迟消息被消费
  - 实例被 resume，context 中有 timeout=true 标记
  - 走 timeout 分支（配置中指定的出边）
```

**单元测试**: `WaitEventHandlerTest`
- 验证 execute() 返回 suspend=true
- 验证 context 设置了 waiting_for_event 和 timeout

**集成测试**: `WaitEventIntegrationTest`
- 执行到 wait_event → 验证 suspended
- 发布匹配的外部事件 → 验证 resume 成功
- 模拟超时 → 验证走 timeout 分支

---

### S8: 节点执行失败 + 重试

**优先级**: P0

```
Given: 工作流定义为 start → risky_task (可能失败) → fallback → end
       配置 maxRetries=3, retryDelayMs=100
       risky_task 的 Handler 前两次抛异常，第三次成功
When:  执行到 risky_task 节点
Then:
  - 第一次失败: 记录到 node_executions (status=failed)
  - 等待 100ms 后重试
  - 第二次失败: 再次记录
  - 第三次成功: 最终 status=completed
  - 实例继续执行 fallback

当 3 次重试全部失败:
Then:
  - 实例状态变为 failed
  - error_log 包含错误详情
  - 消息进入 DLQ
  - 不再执行 fallback
```

**单元测试**: `RetryLogicTest`
- Mock Handler 前 2 次抛异常，第 3 次成功
- 验证 InstanceConsumer 重试了 3 次
- Mock Handler 永远抛异常
- 验证重试耗尽后实例 FAILED

**集成测试**: `RetryIntegrationTest`
- Handler 根据 context 中的计数器决定成功/失败
- 验证重试 3 次后实例状态
- 验证 DLQ 中有消息

---

### S9: 幂等执行（崩溃恢复）

**优先级**: P0 — 这是整个引擎的可靠性基础

```
Given: 工作流有 5 个自动节点
       执行完第 3 个节点后 Engine 进程被 kill -9
       第 3 个节点(node_A)的 node.execute 消息已 ACK
       第 4 个节点(node_B)的 node.execute 消息未 ACK (正在执行中崩溃)
When:  Engine 重启，RabbitMQ 重新投递 node_B 的消息
Then:
  - 消费到 node.execute(instance_id, [node_B])
  - 检查 node_executions: node_B 没有 completed 记录 → 正常执行
  - 如果 node_B 在被 kill 前已执行完并写入 node_executions
    → findCompleted() 返回 true → 跳过 node_B
  - 如果 node_B 在被 kill 前未写入
    → findCompleted() 返回 false → 重新执行 node_B
  - 无论哪种情况，不会重复执行 node_A（已被 ACK 且已记录）
  - 最终实例 completed 且无重复执行记录
```

**集成测试**: `CrashRecoveryIntegrationTest`
- 创建一个 5 节点工作流
- 在第 2 个节点的 Handler 中注入：写入 node_executions 后 throw RuntimeException
- 消费消息 → 验证该节点的 node.execute 消息被 nack（不 ACK）
- 消息重新投递 → 再次消费 → findCompleted 返回 true → 跳过
- 验证后续节点正常执行

---

## 二、触发机制 (S10-S13)

### S10: Strapi 生命周期触发

**优先级**: P0

```
Given: 工作流定义 trigger_config = {
         type: "strapi-lifecycle",
         content_type: "api::article.article",
         event: "article.updated"
       }
       enabled=true, published_at 非空
When:  在 Strapi 管理面板修改一篇文章的 status 字段
Then:
  - afterUpdate 钩子捕获事件
  - 发布 RabbitMQ 消息到 pulse.events, routing_key="strapi.lifecycle"
  - EventBus 消费，通过 EventMatcher 匹配到工作流
  - 创建 WorkflowInstance，context 包含 entity (文章数据) 和 previous_entity
  - 发送 instance.start 消息
```

**集成测试**: `StrapiLifecycleTriggerTest`
- 直接在 Strapi 中创建 article → afterCreate 钩子触发
- 验证 RabbitMQ 中有消息（使用 amqplib 消费验证）
- 配置一个 webhook 工作流 → 验证 EventBus 匹配并创建实例

---

### S11: Webhook 触发

**优先级**: P0

```
Given: Engine EventBus 在 8081 端口运行
       工作流 trigger_config = { type: "webhook", event: "order.created" }
When:  外部系统 POST http://engine:8081/webhook/order.created
      body: { content_type: "order", entity: { id: 1, total: 99.9 } }
Then:
  - 返回 HTTP 200 + { status: "triggered", matched_workflows: 1, instance_ids: [...] }
  - 数据库中创建了一条 status=created 的 workflow_instances 记录
  - RabbitMQ 中有一条 instance.start 消息
```

**集成测试**: `WebhookTriggerIntegrationTest`
- 启动 Engine (MicronautTest)
- POST /webhook/test.event
- 验证响应包含 matched_workflows 和 instance_ids
- 验证数据库中实例已创建

---

### S12: Cron 定时触发

**优先级**: P2

```
Given: 工作流 trigger_config = { type: "cron", cron: "0 9 * * *" }
       已发布且启用
When:  当前时间到达 9:00 AM
Then:
  - EventBus 定时扫描逻辑检测到该工作流
  - 创建实例，context 包含 triggered_by="cron"
  - 发送 instance.start 消息
```

**单元测试**: `CronTriggerTest`
- Mock 时钟，验证到达 cron 表达式时间点触发

---

### S13: MCP 触发

**优先级**: P1

```
Given: Pulse MCP Server 运行
       外部 AI (Claude Desktop) 已配置连接 Pulse MCP Server
When:  AI 调用 trigger_workflow(workflow_key="order_review", input={order_id: 123})
Then:
  - MCP Server 收到 tools/call 请求
  - 匹配 workflow_key="order_review" 的定义
  - 创建实例，context 包含 input 数据
  - 返回 instance_id 和 status="created"
  - instance.start 消息发送到 RabbitMQ
```

**集成测试**: `MCPTriggerTest`
- 启动 MCP Server (MicronautTest)
- POST /mcp/message 发送 tools/call (trigger_workflow)
- 验证返回 instance_id
- 验证数据库中有对应实例

---

## 三、前端编辑器 (S14-S20)

### S14: 拖拽添加节点

**优先级**: P1

```
Given: 编辑器处于设计模式，画布为空
When:  从左侧 NodePanel 拖拽 "AI Task" 节点到画布 (200, 300)
Then:
  - 画布上出现一个新节点
  - 节点类型为 "ai-task"
  - 节点位置为 (200, 300)
  - 节点显示 label "AI Task"
```

**单元测试** (Vitest): `NodePanel.test.tsx`
- 触发 dragStart 事件，验证 dataTransfer 包含 type 和 label
- 验证 onAddNode 回调被调用

**组件测试**: `WorkflowEditor.dragdrop.test.tsx`
- 渲染 WorkflowEditor
- 模拟拖拽 "AI Task" → 验证 nodes state 增加了新节点

---

### S15: 连线编辑

**优先级**: P1

```
Given: 画布上有 node_A (type=start) 和 node_B (type=end)
When:  从 node_A 的 source handle 拖到 node_B 的 target handle
Then:
  - 创建一条新连线 node_A → node_B
  - 连线类型为 smoothstep
  - edges state 增加一条记录
```

**组件测试**: `Canvas.connect.test.tsx`
- 渲染两个节点
- 调用 onConnect({ source: "node_A", target: "node_B" })
- 验证 edges state = [{ id: "node_A-node_B", source: "node_A", target: "node_B" }]

---

### S16: 保存工作流

**优先级**: P0

```
Given: 画布上有自定义的节点和连线
       apiBaseUrl = "http://localhost:1337"
When:  点击 "Save Workflow" 按钮
Then:
  - 调用 POST/PUT /api/workflows
  - body.data 包含序列化的 nodes 和 edges (Strapi 格式)
  - 每个节点包含 id/type/label/position/config
  - 每条边包含 id/source/target/label/condition
  - 成功后 onSave 和 onWorkflowChange 回调被触发
```

**组件测试**: `WorkflowEditor.save.test.tsx`
- Mock fetch POST /api/workflows → 200 { data: {...} }
- 渲染编辑器 with initialNodes/initialEdges
- 点击 Save 按钮
- 验证 fetch 被调用，请求体格式正确
- 验证 onSave 回调收到 nodes 和 edges

---

### S17: 加载工作流

**优先级**: P0

```
Given: Strapi API 返回工作流定义 (含 3 个节点和 2 条边)
       workflowId = "abc123"
When:  编辑器挂载，调用 loadWorkflow("abc123")
Then:
  - GET /api/workflows/abc123
  - 返回的 Strapi 格式节点 → 转换为 React Flow Node[] + Edge[]
  - 3 个节点渲染在画布上，位置和标签正确
  - 2 条连线渲染在节点之间
```

**组件测试**: `WorkflowEditor.load.test.tsx`
- Mock fetch GET /api/workflows/abc123 → 200
- 验证 strapiToReactFlow 转换后 nodes.length=3, edges.length=2

---

### S18: 运行态实时监控

**优先级**: P1

```
Given: 工作流正在执行，当前节点为 node_C
       mode = "view", 编辑器轮询 instance 状态
When:  打开运行态视图
Then:
  - node_C 高亮显示（黄色边框或动画）
  - node_A 和 node_B 已完成 → 绿色
  - 尚未执行的 node_D → 默认颜色
  - 每 2 秒轮询 GET /api/workflow-instances/{id}
  - 当实例 completed 时停止轮询
```

**组件测试**: `WorkflowEditor.viewMode.test.tsx`
- 渲染 mode="view" 的编辑器
- Mock 实例数据：status="running", currentNodeIds=["node_C"]
- 验证 node_C 获得高亮样式

---

### S19: 调试态回放

**优先级**: P2

```
Given: 历史实例已完成执行
       node_executions 表中有 5 条记录（start → A → B → C → end）
When:  进入调试态，选择该实例，点击回放
Then:
  - 节点依次亮起（start → A → B → C → end），每次间隔约 500ms
  - 每步显示该节点的 input 和 output（从 node_executions 读取）
  - 可以暂停、单步前进
```

---

### S20: 属性面板编辑

**优先级**: P1

```
Given: 画布上选中了 node_A
When:  在 PropertiesPanel 中修改 label 为 "New Label"
      点击 Apply
Then:
  - node_A 的 data.label 更新为 "New Label"
  - 画布上节点显示立即更新
  - onUpdateNode 回调被调用
```

**组件测试**: `PropertiesPanel.test.tsx`
- 渲染 Panel with selectedNode props
- 修改 label input → 点击 Apply
- 验证 onUpdateNode 收到更新后的 data

---

## 四、MCP 集成 (S21-S24)

### S21: AI 查询工作流列表

**优先级**: P1

```
Given: Pulse MCP Server 运行，数据库中有 3 个已发布工作流
When:  MCP Client 发送 tools/call (list_workflows)
Then:
  - 返回 JSON-RPC 格式响应
  - result.content.text 包含 3 个工作流的摘要信息
  - 每个摘要包含 documentId、name、key、enabled
```

**集成测试**: `MCPServerToolsTest`
- 在数据库中插入 3 个 workflow 记录
- POST /mcp/message → method=tools/call, params.name=list_workflows
- 验证响应 JSON-RPC 格式
- 验证 result 中包含 3 个 workflows

---

### S22: AI 触发工作流

**优先级**: P0

```
Given: MCP Server 已连接 Engine
       工作流定义 key="article_review", 已发布
When:  AI 调用 trigger_workflow({ workflow_key: "article_review", input: { article_id: 123 } })
Then:
  - 查找 key="article_review" 的定义
  - 创建 instance，context 包含 input
  - 发送 instance.start 到 RabbitMQ
  - 返回 instance_id
```

**集成测试**: `MCPServerTriggerTest`
- POST /mcp/message → tools/call trigger_workflow
- 验证返回 instance_id
- 验证数据库中 instance 已创建

---

### S23: AI 查询实例状态

**优先级**: P1

```
Given: 实例 instance_id="abc" 状态为 running, 当前节点为 node_C
When:  AI 调用 get_instance({ instance_id: "abc" })
Then:
  - 返回实例状态、当前节点、开始时间、上下文
  - status = "running"
  - currentNodeIds = ["node_C"]
```

**集成测试**: `MCPServerGetInstanceTest`
- 在数据库中创建 running 状态的实例
- POST /mcp/message → tools/call get_instance(abc)
- 验证返回 status=running, currentNodeIds=[node_C]

---

### S24: 工作流节点调用外部 MCP 工具

**优先级**: P2

```
Given: MCP Server "external-db" 已注册到 MCP Client Manager
       工作流中有 mcp-tool 节点，配置 server="external-db", tool="query_users"
When:  执行到 mcp-tool 节点
Then:
  - MCPClientManager.callTool("external-db", "query_users", args)
  - 调用外部 MCP Server → 获取结果
  - 结果根据 result_mapping 写入 context
  - 流程继续
```

**单元测试**: `MCPClientManagerTest`
- Mock 外部 MCP Server 连接
- 验证 listTools 返回工具列表
- 验证 callTool 返回正确结果

---

## 五、健壮性 (S25-S29)

### S25: Engine 崩溃恢复

**优先级**: P0

```
Given: RabbitMQ 中有 1 条 node.execute 消息 (instance_i, [node_X])
       node_X 尚未执行（node_executions 中无记录）
When:  Engine 消费消息，执行 node_X 时被 kill
      消息未 ACK，RabbitMQ 重新投递
      新 Engine 消费该消息
Then:
  - 检查 node_executions: node_X 无 completed 记录 → 执行 node_X
  - 执行成功 → ACK 消息
  - 实例继续流转或完成
```

**集成测试**: `CrashRecoveryTest`
- 创建 instance + 发布 node.execute 消息
- 第一个 handler 执行一半抛 RuntimeException
- 验证消息被 nack（不 ACK）
- 第二个 handler 消费 → 幂等检查 → 正常执行
- 验证最终 instance completed

---

### S26: 并发更新冲突（乐观锁）

**优先级**: P1

```
Given: 实例 instance_1 的 lock_version = 3
       Executor_A 和 Executor_B 同时尝试更新
When:  Executor_A 先更新 (lock_version = 3, new_version = 4) → 成功
       Executor_B 尝试更新 (lock_version = 3) → 失败
Then:
  - Executor_B 收到版本冲突异常
  - Executor_B 重新加载实例 (lock_version = 4)
  - Executor_B 重新执行节点
  - 最终数据一致
```

**单元测试**: `InstanceRepositoryTest.lockVersionTest()`
- 创建实例 lock_version=3
- 线程 A updateStatus → lock_version 变为 4
- 线程 B 用旧 version=3 更新 → 更新 0 行
- 验证 B 检测到冲突

---

### S27: 死信队列处理

**优先级**: P1

```
Given: 工作流中有节点 node_X，处理器永远失败
       maxRetries=3 已耗尽
       RabbitMQ DLQ 已配置
When:  node_X 的执行消息被 nack (requeue=false)
Then:
  - 消息进入 pulse.node.execute.dlq
  - DLQ 消费者记录日志: instance_id, node_id, 错误原因, 时间戳
  - 实例状态变为 failed
  - error_log 追加错误记录
```

**集成测试**: `DLQIntegrationTest`
- 声明 DLQ 并绑定
- Handler 始终返回 failed
- 验证最终消息出现在 DLQ
- 验证实例 status=failed

---

### S28: 心跳监测

**优先级**: P2

```
Given: Executor 配置 heartbeatIntervalMs=30000
       实例 status=running
When:  执行器每 30 秒更新 last_heartbeat
      若超过 90 秒未更新（3 个周期）
Then:
  - 监控系统（Prometheus 或 DB 查询）可检测到僵尸实例
  - 告警通知管理员
```

**单元测试**: `HeartbeatTest`
- 验证 InstanceRepository.updateHeartbeat() 更新时间戳
- 验证查询：last_heartbeat < NOW() - 90s 的 running 实例

---

### S29: 等待超时处理

**优先级**: P1

```
Given: 工作流中有 wait_event 节点，timeout_seconds=300
       RabbitMQ 延迟队列已配置
       实例在 wait_event 节点 suspended
When:  wait_event 节点执行时，向延迟队列发送超时消息
       300 秒后延迟消息被消费
       Executor 收到超时消息
Then:
  - context 中有 timeout=true
  - wait_event 节点返回 next="timeout"
  - 流程走 timeout 出边（如 → 自动驳回 → 通知管理员）
  - 实例正常完成
```

**集成测试**: `TimeoutIntegrationTest`
- 设置 timeout_seconds=1 (测试用短延迟)
- 验证 1 秒后实例被 resume
- 验证 context 中有 timeout=true
- 验证走的是 timeout 分支

---

## 六、权限与安全 (S30-S32)

### S30: Designer 角色 CRUD

**优先级**: P1

```
Given: 用户角色为 Workflow Designer
       Strapi RBAC 已配置：Designer 对 Workflow 有完整 CRUD 权限
When:  Designer 用户请求:
       POST /api/workflows → 201 Created
       PUT /api/workflows/{id} → 200 OK (version 递增)
       DELETE /api/workflows/{id} → 200 OK
       GET /api/workflow-instances → 200 OK (查看所有实例)
Then:
  - 所有请求被授权
```

**集成测试**: `RBACDesignerTest`
- 用 Designer 角色 token 调用 API
- 验证 CRUD 全部成功

---

### S31: Viewer 角色只读

**优先级**: P1

```
Given: 用户角色为 Workflow Viewer
When:  Viewer 用户:
       GET /api/workflows → 200 OK
       POST /api/workflows → 403 Forbidden
       PUT /api/workflows/{id} → 403 Forbidden
       DELETE /api/workflows/{id} → 403 Forbidden
Then:
  - 读操作正常
  - 写操作被拒绝
```

**集成测试**: `RBACViewerTest`
- 用 Viewer 角色 token 调用 API
- 验证 GET 成功，POST/PUT/DELETE 返回 403

---

### S32: 实例数据脱敏

**优先级**: P2

```
Given: 实例 context 中有敏感字段: { user_email: "a@b.com", credit_card: "****" }
       Viewer 角色请求 GET /api/workflow-instances/{id}
When:  Viewer 查看实例
Then:
  - context 中的 user_email 被脱敏: "a***@b.com"
  - credit_card 字段被完全移除
  - 非敏感字段正常返回

When:  Designer 查看同一实例
Then:
  - context 完整返回，无脱敏
```

**单元测试**: `ContextMaskingTest`
- 验证脱敏逻辑对 email 的处理
- 验证敏感字段白名单过滤

---

## 七、实例可见性与执行历史 (S33-S38)

### S33: 工作流实例列表

**优先级**: P0

```
Given: 工作流 "文章审核" 已被触发了 15 次（10 完成、2 失败、3 暂停中）
When:  用户打开该工作流的实例列表页
Then:
  - 显示 15 条实例记录，按创建时间倒序
  - 每条显示: 实例 documentId、状态（带颜色标记）、触发方式、触发时间、耗时
  - 可按状态筛选（全部/运行中/已完成/失败/暂停）
  - 可点击某条进入详情页
  - API: GET /api/workflow-instances?filters[workflow_id]={id}&sort=createdAt:desc
```

**单元测试**: `useInstance.test.ts` (扩展)
- Mock fetch GET /api/workflow-instances?filters[workflow_id]=x
- 验证返回的实例列表包含所有状态类型
- 验证错误状态的处理

**集成测试**: `InstanceListTest`
- 在 DB 中创建 15 条不同状态的实例
- 调用 Strapi API → 验证返回 15 条
- 按 status 筛选 → 验证筛选正确

---

### S34: 实例执行详情 — 画布高亮执行路径

**优先级**: P0

```
Given: 实例 #42 已完成执行（start → AI审核 → 条件判断(true) → 内容发布 → end）
       有 5 条 node_executions 记录
When:  用户点击查看实例 #42 的详情，mode="instance"
Then:
  - 画布加载该实例对应版本的工作流定义
  - 已执行节点显示绿色边框 + 绿色 Handle
  - 节点之间实际走过的连线高亮为绿色，线宽加粗
  - 未经过的分支（如"拒绝"分支）显示灰色/半透明
  - 当前节点（如果是 running/suspended 状态）显示黄色脉冲动画
  - 每个已执行节点旁标注执行顺序编号（① ② ③ ④ ⑤）
```

**组件测试**: `WorkflowEditor.instanceMode.test.tsx`
- 渲染 mode="instance" + 传入 instance 数据
- Mock node_executions: [{node_id:"start",status:"completed"}, {node_id:"ai_review",status:"completed"}, ...]
- 验证 start 节点有绿色样式
- 验证 ai_review 节点有绿色样式
- 验证 edge start→ai_review 有高亮样式
- 验证未经的分支 edge（condition→reject）有灰色样式
- 验证未执行节点 end_fail 是默认/灰色样式

---

### S35: 实例执行详情 — 节点级输入输出

**优先级**: P0

```
Given: 实例 #42 的 node_executions 记录完整，每条包含 input 和 output
When:  用户在实例详情画布上点击 "AI审核" 节点
Then:
  - 弹窗/侧栏显示:
    - 节点类型: ai-task
    - 节点标签: AI审核
    - 开始时间: 2026-08-12T10:00:00.100Z
    - 完成时间: 2026-08-12T10:00:02.400Z
    - 耗时: 2.3s
    - input: { article_body: "...", article_title: "...", ... }
    - output: { approved: true, reason: "内容合规", suggested_tags: [...] }
  - 如果是失败节点: 额外显示 error_message 和重试次数
  - API: GET /api/node-executions?filters[instance_id]={id}&filters[node_id]={nodeId}
```

**组件测试**: `NodeExecutionDetail.test.tsx`
- 渲染节点详情面板
- 传入 node_execution 数据（包含 input/output/status/completed 等）
- 验证显示耗时、input、output
- 验证 failed 状态的节点显示 error_message
- 验证 completed 状态的节点无错误信息

**集成测试**: `NodeExecutionDetailIntegrationTest`
- 在 DB 中创建 node_execution 记录
- 调用 API 获取该记录
- 验证 input/output 数据完整

---

### S36: 执行历史时间线

**优先级**: P1

```
Given: 实例 #42 有 5 条 node_executions，按 started_at 排序
When:  用户查看执行历史时间线视图
Then:
  - 按时间顺序垂直展示:
    T+0ms     ① start          ✅ 完成 (耗时 <1ms)
    T+10ms    ② AI审核          ✅ 完成 (耗时 2.3s)
    T+2310ms  ③ 条件判断         ✅ 完成 (耗时 <1ms, →true分支)
    T+2320ms  ④ 内容发布         ✅ 完成 (耗时 0.5s)
    T+2820ms  ⑤ end             ✅ 完成 (耗时 <1ms)
  - 每条显示: 序号、节点标签、状态图标(✅/❌/⏸)、耗时
  - 可折叠/展开查看每条 input/output
  - 如果实例还在运行中: 最后一项显示 ⏳ 动画 + "执行中..."
  - API: GET /api/node-executions?filters[instance_id]={id}&sort=started_at:asc
```

**组件测试**: `ExecutionTimeline.test.tsx`
- 传入 5 条 node_execution 记录
- 验证渲染了 5 行
- 验证耗时计算正确（completed_at - started_at）
- 验证 failed 的记录显示 ❌
- 验证 running 状态的最后一条显示 ⏳

---

### S37: 运行中实例的实时干预

**优先级**: P0

```
Given: 实例 #99 正在运行，当前卡在 user_task 节点等待审批
       status=suspended, currentNodeIds=["user_task_1"]
When:  管理员在实例详情页中看到:
Then:
  - 画布上 user_task_1 节点显示蓝色暂停图标
  - 详情面板显示:
    - 等待原因: "待审批 (assignee_role: editor)"
    - 暂停时长: "已等待 5 分 32 秒"（实时更新）
    - 审批选项按钮: [通过] [拒绝]
  - 当前用户的 UI 上下文允许提交审批结果

When:  管理员点击 [通过] 并填写 comment="已审核通过"
Then:
  - 调用 POST /api/workflow-instances/{id}/resume
  - body: { action: "通过", comment: "已审核通过", approved_by: "admin" }
  - 实例恢复运行
  - 画布上当前节点变为绿色
  - 进度继续向下一个节点推进

When:  管理员需要更激进的干预:
Then:
  - [跳过当前节点] → 伪造一个 output，强制继续到下一节点
  - [修改上下文] → 打开 context 编辑器 → 修改变量值 → 保存后继续
  - [强制失败] → 实例直接标记为 failed
  - [重试失败节点] → 如果实例是 failed 状态，提供重试按钮
```

**集成测试**: `InstanceInterventionTest`
- 创建 suspended 实例（卡在 user_task）
- 调用 POST /api/workflow-instances/{id}/resume
- 验证实例状态变为 running
- 验证 context 包含 action/comment/approved_by
- 验证当前节点推进到 user_task 的下一个节点

---

### S38: 工作流运行统计

**优先级**: P1

```
Given: 工作流 "文章审核" 累计执行 100 次
       85 次 completed, 15 次 failed
       其中 AI审核 节点: 5 次失败, 95 次成功
       条件分支: true 分支走了 80 次, false 分支走了 20 次
When:  用户查看该工作流的统计面板
Then:
  - 显示:
    成功率: 85%                          (85/100)
    平均耗时: 3.2s
    P50: 2.8s / P95: 6.1s / P99: 12.3s
    执行量趋势: 按日期柱状图（近 30 天）
  
  - 节点失败率:
    start         0% (0/100)
    AI审核         5% (5/100)
    条件判断        0% (0/100)
    内容发布        3% (3/100)
    end            0% (0/100)
  
  - 分支频率:
    条件判断 → true (通过):  80%
    条件判断 → false (拒绝): 20%
    
  - API: GET /api/workflow-instances?filters[workflow_id]={id}&status=completed → 计算统计
         GET /api/node-executions?filters[instance_id][$in]=[...] → 聚合节点统计
```

**单元测试**: `WorkflowStatsTest`
- Mock 100 条 instance + 500 条 node_execution
- 验证成功率计算、P50/P95/P99 计算
- 验证节点失败率聚合
- 验证分支频率统计

---

## 测试文件清单

```
pulse-engine/
├── core/src/test/kotlin/com/pulse/engine/
│   ├── model/
│   │   └── NodeResultTest.kt                    # S1, S8
│   └── spi/
│       └── NodeHandlerTest.kt                   # Handler contract
│
├── executor/src/test/kotlin/com/pulse/engine/executor/
│   ├── WorkflowEngineTest.kt                    # S1, S2
│   ├── NodeDispatcherTest.kt                    # Handler registry
│   ├── InstanceConsumerTest.kt                  # S1, S8, S9
│   ├── InstanceRepositoryTest.kt                # S26
│   ├── ExecutionRecorderTest.kt                 # S9
│   ├── RabbitMQPublisherTest.kt                 # S1
│   └── handlers/
│       ├── ConditionHandlerTest.kt              # S2
│       ├── StartHandlerTest.kt                  # S1
│       ├── EndHandlerTest.kt                    # S1
│       ├── ParallelHandlerTest.kt               # S3
│       ├── JoinHandlerTest.kt                   # S3, S4
│       ├── UserTaskHandlerTest.kt               # S6
│       ├── WaitEventHandlerTest.kt              # S7
│       ├── TimerHandlerTest.kt                  # S29
│       ├── StrapiEntityHandlerTest.kt           # S1
│       └── RetryLogicTest.kt                    # S8
│
├── eventbus/src/test/kotlin/com/pulse/engine/eventbus/
│   ├── EventMatcherTest.kt                      # S10
│   ├── InstanceCreatorTest.kt                   # S10, S11
│   └── WebhookControllerTest.kt                 # S11
│
├── mcp-server/src/test/kotlin/com/pulse/engine/mcp/server/
│   ├── WorkflowMCPServerTest.kt                 # S21
│   └── MCPToolsTest.kt                          # S22, S23
│
└── mcp-client/src/test/kotlin/com/pulse/engine/mcp/client/
    └── MCPClientManagerTest.kt                  # S24

pulse-platform/
├── strapi/src/__tests__/
│   ├── api/
│   │   ├── workflow.test.ts                     # S30, S31
│   │   ├── workflow-instance.test.ts            # S26, S32
│   │   └── lifecycle-hooks.test.ts              # S10
│   └── extensions/
│       └── rbac-setup.test.ts                   # S30, S31
│
└── packages/workflow-editor/src/__tests__/
    ├── WorkflowEditor.test.tsx                   # S14, S16, S17
    ├── NodePanel.test.tsx                        # S14
    ├── PropertiesPanel.test.tsx                  # S20
    ├── Canvas.test.tsx                           # S15, S18
    ├── strapiAdapter.test.ts                     # S16, S17
    ├── useWorkflow.test.ts                       # S16, S17
    └── nodes/
        └── CustomNodes.test.tsx                  # S14

Integration tests (separate source set):
├── pulse-engine/src/integrationTest/kotlin/
│   ├── LinearExecutionIntegrationTest.kt         # S1
│   ├── ConditionBranchIntegrationTest.kt         # S2
│   ├── ParallelJoinIntegrationTest.kt            # S3
│   ├── UserTaskResumeIntegrationTest.kt           # S6
│   ├── SubWorkflowIntegrationTest.kt             # S5
│   ├── RetryIntegrationTest.kt                   # S8
│   ├── CrashRecoveryIntegrationTest.kt           # S9, S25
│   ├── WaitEventIntegrationTest.kt               # S7
│   ├── TimeoutIntegrationTest.kt                 # S29
│   ├── DLQIntegrationTest.kt                     # S27
│   ├── WebhookTriggerIntegrationTest.kt          # S11
│   └── MCPServerIntegrationTest.kt               # S21, S22, S23
│
└── pulse-platform/e2e/
    ├── full-flow.spec.ts                         # S10 → S1 (end-to-end)
    ├── approval-flow.spec.ts                     # S6 (Strapi UI trigger + resume)
    ├── crash-recovery.spec.ts                    # S25
    └── mcp-trigger.spec.ts                       # S22

    ├── mcp-trigger.spec.ts                       # S22
    ├── instance-list.spec.ts                     # S33
    └── instance-detail.spec.ts                   # S34, S35, S36

Additional tests for S33-S38:
├── pulse-platform/packages/workflow-editor/src/__tests__/
│   ├── ExecutionTimeline.test.tsx                # S36
│   ├── NodeExecutionDetail.test.tsx              # S35
│   └── WorkflowStats.test.ts                    # S38
├── pulse-platform/strapi/src/__tests__/
│   └── api/instance-list.test.ts                # S33
└── pulse-engine/src/integrationTest/kotlin/
    ├── InstanceListTest.kt                       # S33
    ├── InstanceInterventionTest.kt               # S37
    └── NodeExecutionDetailIntegrationTest.kt     # S35

Total: ~50 test files

---

## 场景分布图

```
执行核心    ████████  S1-S9   ( 9)
触发机制    ████      S10-S13 ( 4)
前端编辑器  ███████   S14-S20 ( 7)
MCP 集成    ████      S21-S24 ( 4)
健壮性      █████     S25-S29 ( 5)
权限安全    ███       S30-S32 ( 3)
实例可见性  ██████    S33-S38 ( 6)
```

---

## 测试优先级汇总

| 优先级 | 测试数量 | 场景 |
|--------|---------|------|
| **P0** | 18 | S1, S2, S3, S6, S8, S9, S10, S11, S16, S17, S22, S25, S33, S34, S35, S37 |
| **P1** | 14 | S4, S5, S7, S13, S14, S15, S18, S20, S21, S23, S26, S27, S29, S36, S38 |
| **P2** | 6 | S12, S19, S24, S28, S32 |

**P0 先行 — 覆盖核心执行+触发+可靠性+实例可见性的最基本链路。P1 补充分支和交互。P2 补齐边缘场景。**
