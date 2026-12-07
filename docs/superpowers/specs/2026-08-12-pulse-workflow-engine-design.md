# Pulse 工作流引擎设计文档 v3.0

## 产品定位

**Pulse** — Strapi 原生 AI 可编排内容自动化平台。

不做通用工作流引擎，而是深度绑定 Strapi 5 的内容编排引擎。让内容运营人员用"业务语言"编排自动化流程，让 AI 通过 MCP 协议发现、触发、编排这些流程。

### 与通用引擎的核心差异

| 维度 | 通用引擎 (Camunda/Temporal/n8n) | Pulse |
|------|-----|-------|
| CMS 集成 | 通过 API 调用，松耦合 | 原生绑定，共享数据库 |
| 节点语言 | 技术术语（HTTP、Script） | 业务术语（审核、发布、翻译） |
| 可视化 | 设计态分离 | 设计-运行-调试三态合一 |
| AI 能力 | 需要手动配置 HTTP 节点 | 一等公民节点，MCP 原生支持 |
| 调试体验 | 查日志 | 画布重放、逐步调试 |
| 嵌入体验 | iframe 割裂 | Strapi Plugin / React 组件库 |
| 目标用户 | 开发者 | 内容运营 + 开发者 |

---

## 一、整体架构

### 1.1 服务清单

| 服务 | 职责 | 技术栈 |
|------|------|--------|
| Strapi 5 | 工作流定义管理、实例状态存储、节点类型库、MCP Server 注册表、权限管理、编辑器宿主 | Node.js / Strapi 5 |
| PostgreSQL | 共享数据库，Strapi 和引擎直连同一库 | PostgreSQL |
| pulse-engine | EventBus + Executor + MCP Client Manager + MCP Server | Micronaut (Java/Kotlin) |
| RabbitMQ | 消息队列：实例启动、节点执行、延迟、死信 | RabbitMQ |

部署策略：低流量时 engine 作为单一进程，内部配置开关控制模块启停；高流量时可拆分为独立容器水平扩展。

### 1.2 通信方式

- **Strapi ↔ Engine**：共享 PostgreSQL，不通过 REST API。Strapi 负责管理界面读写，Engine 直连数据库读写实例状态和节点执行记录。避免 REST 延迟和单点故障。
- **EventBus → Executor**：通过 RabbitMQ 队列传递消息。
- **Strapi 生命周期钩子 → EventBus**：插件中注册钩子，直接向 RabbitMQ 发送事件消息。
- **外部事件 → EventBus**：Webhook、定时器、外部消息队列等。

### 1.3 架构图

```
                    外部系统 (Webhook / Cron / 消息队列)
                            │
                            ▼
┌───────────────────────────────────────────────────────────────┐
│                    Strapi 5 (主应用)                          │
│                                                               │
│  ┌─────────────────────────────────────────────────────────┐  │
│  │  工作流编辑器 Plugin (三态合一画布)                       │  │
│  │  - 设计态：拖拽节点、连线、配置属性                       │  │
│  │  - 运行态：实例执行状态实时展示，支持暂停/跳过/干预       │  │
│  │  - 调试态：模拟执行、逐步调试、时间旅行、实例重放         │  │
│  │  - 节点库（语义化分类）                                   │  │
│  │  - MCP 工具面板（动态发现 MCP 工具）                      │  │
│  └─────────────────────────────────────────────────────────┘  │
│                                                               │
│  ┌─────────────────────────────────────────────────────────┐  │
│  │  MCP Server 管理页面                                     │  │
│  │  - 注册/编辑 MCP Server 连接                             │  │
│  │  - 浏览 Tools / Resources                                │  │
│  │  - 白名单控制                                            │  │
│  └─────────────────────────────────────────────────────────┘  │
│                                                               │
│  ┌─────────────────────────────────────────────────────────┐  │
│  │  权限管理 (RBAC)                                         │  │
│  │  - Workflow Designer / Viewer 角色                       │  │
│  │  - 节点级权限 / 实例数据脱敏                              │  │
│  └─────────────────────────────────────────────────────────┘  │
│                                                               │
│  ┌─────────────────────────────────────────────────────────┐  │
│  │  Strapi Content-Types                                     │  │
│  │  - Workflow, WorkflowInstance, NodeExecution             │  │
│  │  - MCPServerRegistry, NodeType, EventDefinition          │  │
│  └─────────────────────────────────────────────────────────┘  │
│                                                               │
│  ┌─────────────────────────────────────────────────────────┐  │
│  │  生命周期钩子 (afterCreate / afterUpdate 等)             │  │
│  │  → 检测数据变化，发布事件到 RabbitMQ                      │  │
│  └─────────────────────────────────────────────────────────┘  │
└──────────┬────────────────────────────────────────────────────┘
           │
           │ 共享数据库
           ▼
┌───────────────────────────────────────────────────────────────┐
│                     PostgreSQL                                │
│  - workflows, workflow_instances, node_executions             │
│  - mcp_server_registry, event_definitions, node_types         │
│  - Strapi 核心表                                              │
└──────────┬────────────────────────────────────────────────────┘
           │
           │ 直连 (R2DBC)
           ▼
┌───────────────────────────────────────────────────────────────┐
│               pulse-engine (Micronaut)                        │
│                                                               │
│  ┌─────────────────┐  ┌─────────────────┐                    │
│  │  EventBus 模块   │  │  Executor 模块   │                    │
│  │  - 接收外部事件   │  │  - 事件驱动分段  │                    │
│  │  - 匹配工作流定义 │  │  - 单节点执行    │                    │
│  │  - 创建实例       │  │  - 状态更新      │                    │
│  │  - 发送启动消息   │  │  - 暂停/恢复     │                    │
│  └────────┬────────┘  └────────┬────────┘                    │
│           │                    │                              │
│  ┌────────┴────────────────────┴─────────────────────────┐   │
│  │           MCP Client Manager                          │   │
│  │  - 管理多 MCP Server 连接池                           │   │
│  │  - 支持 stdio / HTTP-SSE transport                  │   │
│  │  - 工具/资源发现与缓存                                │   │
│  └──────────────────────────────────────────────────────┘   │
│                                                               │
│  ┌──────────────────────────────────────────────────────┐   │
│  │           MCP Server (内置)                           │   │
│  │  - SSE 端点: /mcp/sse                                │   │
│  │  - Tools: list_workflows, trigger_workflow,          │   │
│  │           get_instance, cancel_instance 等            │   │
│  │  - Resources: workflow:// 资源 URI                    │   │
│  └──────────────────────────────────────────────────────┘   │
└──────────┬────────────────────────────────────────────────────┘
           │
           │ MCP 协议
           ▼
┌───────────────────────────────────────────────────────────────┐
│              外部 MCP Servers                                 │
│  ┌──────────┐  ┌──────────┐  ┌──────────┐  ┌──────────────┐  │
│  │ 数据库   │  │ 文件系统  │  │ LLM 模型  │  │  第三方 API  │  │
│  │ Server   │  │ Server   │  │ Server   │  │  Server      │  │
│  └──────────┘  └──────────┘  └──────────┘  └──────────────┘  │
└───────────────────────────────────────────────────────────────┘
           │
           │ MCP 协议
           ▼
┌───────────────────────────────────────────────────────────────┐
│              外部 MCP Clients                                 │
│  ┌──────────────┐  ┌──────────────┐  ┌──────────────────────┐ │
│  │ Claude Desktop│  │ 自研 AI 助手  │  │  其他 MCP Client    │ │
│  └──────────────┘  └──────────────┘  └──────────────────────┘ │
└───────────────────────────────────────────────────────────────┘

┌───────────────────────────────────────────────────────────────┐
│                     RabbitMQ                                  │
│  - Exchange: pulse.events                                    │
│  - Queue: pulse.instance.start + .dlq                        │
│  - Queue: pulse.node.execute + .dlq                          │
│  - Queue: pulse.node.delay (延迟/超时)                        │
│  - Queue: pulse.instance.resume                              │
└───────────────────────────────────────────────────────────────┘
```

### 1.4 部署架构（Docker 容器视图）

```
┌─────────────────────────────────────────────────────────────────┐
│                      Docker Compose / K8s                        │
│                                                                 │
│  ┌───────────────────┐  ┌───────────────────┐                   │
│  │   strapi          │  │   strapi          │  (可水平扩展)     │
│  │   Port: 1337      │  │   Port: 1337      │                   │
│  └────────┬──────────┘  └────────┬──────────┘                   │
│           │                      │                               │
│  ┌────────┴──────────────────────┴──────────┐                   │
│  │           PostgreSQL :5432               │                   │
│  └────────┬─────────────────────────────────┘                   │
│           │                                                     │
│  ┌────────┴─────────────────────────────────┐                   │
│  │           RabbitMQ :5672 (Mgmt :15672)   │                   │
│  └────────┬─────────────────────────────────┘                   │
│           │                                                     │
│  ┌────────┴─────────────────────────────────┐                   │
│  │           pulse-engine :8080             │                   │
│  │  modules: eventbus, executor,            │                   │
│  │           mcp-client, mcp-server         │                   │
│  │  (单进程，配置开关控制；高流量时拆分)     │                   │
│  └──────────────────────────────────────────┘                   │
└─────────────────────────────────────────────────────────────────┘
```

---

## 二、数据模型

### 2.1 工作流定义 (Workflow)

存储工作流的完整结构定义。关键字段：

- `id`: UUID 主键
- `name`: 工作流名称
- `key`: 唯一标识，用于触发匹配
- `description`: 描述
- `category`: 分类
- `enabled`: 是否启用
- `version`: 版本号（修改时递增，运行中的实例绑定旧版本）
- `published_at`: 发布时间（只有已发布的才能被触发）
- `nodes`: JSON 数组，每个节点包含 `id, type, label, position, config`
- `edges`: JSON 数组，每条边包含 `id, source, target, label, condition`
- `trigger_config`: JSON，包含 `type, content_type, event, conditions`

### 2.2 工作流实例 (WorkflowInstance)

每次工作流被触发时创建。关键字段：

- `id`: UUID 主键
- `workflow_id`: 关联的工作流定义
- `workflow_version`: 执行时使用的定义版本
- `status`: 枚举 `created | running | suspended | completed | failed | cancelled`
- `current_node_ids`: JSON 数组，当前活跃节点（支持并行）
- `context`: JSON，流程变量
- `owner_id`: 触发者 ID
- `started_at`, `completed_at`: 时间戳
- `last_heartbeat`: 最后心跳时间
- `retry_count`: 重试次数
- `lock_version`: 乐观锁版本号
- `error_log`: JSON 数组，错误日志

### 2.3 节点执行记录 (NodeExecution)

每个节点的每次执行产生一条记录，是实现幂等执行的关键。

- `id`: UUID 主键
- `instance_id`: 关联的实例
- `node_id`: 对应 Workflow.nodes[].id
- `node_type`: 节点类型
- `status`: 枚举 `pending | running | completed | failed`
- `input`: JSON，节点输入
- `output`: JSON，节点输出
- `error_message`: 错误信息
- `started_at`, `completed_at`: 时间戳

索引：`(instance_id, node_id, status)` 用于幂等检查。

### 2.4 MCP Server 注册表 (MCPServerRegistry)

- `id`: UUID 主键
- `name`: 唯一名称
- `description`: 描述
- `transport`: 枚举 `stdio | http-sse`
- `command`, `args`, `env`: stdio 模式配置
- `url`, `headers`: HTTP-SSE 模式配置
- `timeout_ms`: 超时时间
- `allowed_tools`: JSON 数组，工具白名单
- `enabled`: 是否启用

### 2.5 节点类型定义 (NodeType)

供前端编辑器动态渲染属性面板。包含：`type, label, category, icon, description, config_schema`（JSON Schema 格式）。

---

## 三、执行模型：事件驱动分段执行

### 3.1 核心原则

**每次只执行一个节点，然后重新入队。**

```
消费消息 → 加载实例 → 幂等检查 → 执行当前节点 → 记录执行结果
→ 合并上下文 → 计算下一节点 → 更新实例状态
→ 有下一节点？发送新消息入队 : 流程结束
→ ACK 当前消息
```

### 3.2 设计原因

- 一次消费执行全部节点会长时间占用 RabbitMQ 连接
- 中途崩溃需要从头重试，浪费资源
- 分段执行：崩溃只影响当前节点，重试代价小
- 天然支持分布式，不同节点可被不同执行器实例处理

### 3.3 三种节点执行行为

**自动节点**（AI 任务、条件判断、内容操作、MCP 工具等）：
处理器返回 `suspend: false`，执行器自动计算下一节点，发送新消息，继续流转。连续自动节点之间只有毫秒级延迟。

**手动节点**（人工审批、手动确认）：
处理器返回 `suspend: true`，实例状态改为 `suspended`，不发送下一节点消息。用户完成操作后调用恢复接口，发送 `instance.resume` 消息，执行器恢复执行。

**等待事件节点**（等待外部系统回调）：
处理器返回 `suspend: true`，向事件总线注册临时监听器。外部事件到达时匹配并恢复。必须配置超时时间，超时后通过延迟队列触发超时分支。

### 3.4 暂停与恢复

暂停：状态 → `suspended`，`current_node_ids` 保留当前节点。
恢复：外部系统调用恢复接口 → 合并恢复数据到上下文 → 清空当前节点 → 计算下一节点 → 发送执行消息。

### 3.5 并行分支与汇聚

并行分支：多个后继节点同时放入 `current_node_ids`，分别发送执行消息。
汇聚策略：
- ALL：等待所有分支完成
- ANY：任一完成即继续
- N/M：指定数量完成

条件不满足时汇聚节点返回 `suspend: true`，等待剩余分支。

---

## 四、触发机制

### 4.1 主要路径：Strapi 生命周期钩子

```
用户操作 Strapi UI（如点击审核按钮）
→ Strapi 更新数据
→ 事务提交成功，触发 afterUpdate 钩子
→ 钩子对比新旧数据，匹配工作流的 trigger_config
→ 发布事件到 RabbitMQ
→ EventBus 消费，创建实例 (status=created)
→ 发送 instance.start 消息
→ Executor 消费，加载定义和实例，开始执行循环
```

全程延迟在毫秒级。

### 4.2 其他路径

- **Webhook**：外部系统 HTTP 调用 EventBus 端点，验证签名后匹配工作流
- **Cron**：EventBus 内置定时扫描，检查 `trigger_config.type === 'cron'` 的工作流
- **MCP**：外部 AI 通过 MCP 协议调用 `trigger_workflow` 工具

---

## 五、节点类型体系

所有节点使用业务语言命名，非技术术语。

### 5.1 流程控制

| 节点 | 说明 |
|------|------|
| 开始 | 流程入口 |
| 结束 | 流程出口 |
| 条件判断 | 根据表达式分流到不同分支 |
| 并行分支 | 同时启动多个分支 |
| 汇聚 | 等待多个分支完成（ALL/ANY/N） |
| 子流程 | 调用另一个已发布的工作流 |

### 5.2 内容操作

| 节点 | 说明 |
|------|------|
| 内容操作 | 直接操作 Strapi Content-Type（CRUD/发布），无需配置 API 地址和认证 |
| 内容转换 | 字段映射、格式转换、数据清洗 |

### 5.3 AI 能力

| 节点 | 说明 |
|------|------|
| AI 任务 | 通过 MCP 调用 LLM 执行通用任务 |
| AI 分类 | 自动对内容进行分类或打标签 |
| AI 翻译 | 自动翻译内容到其他语言版本 |
| AI 内容生成 | 根据标题和概要生成初稿 |

### 5.4 人工交互

| 节点 | 说明 |
|------|------|
| 人工审批 | 暂停流程，等待指定角色在 UI 上操作 |
| 通知 | 发送消息、邮件、站内信 |

### 5.5 外部集成

| 节点 | 说明 |
|------|------|
| MCP 工具 | 调用任意已注册 MCP Server 的工具，Schema 自动映射为配置表单 |
| Webhook | 调用外部 HTTP 接口 |

### 5.6 调度

| 节点 | 说明 |
|------|------|
| 定时器 | 延迟指定时间后继续执行 |
| 等待事件 | 暂停流程，等待指定外部事件，必须配置超时和超时分支 |

### 节点接口定义

```java
public interface NodeHandler {
    Mono<NodeResult> execute(NodeConfig config, Map<String, Object> context);
    default Mono<Void> compensate(NodeConfig config, Map<String, Object> context) {
        return Mono.empty();
    }
}

public class NodeResult {
    Map<String, Object> output;  // 节点输出
    String next;                 // 出边标识 (default/true/false/...)
    boolean suspend;             // 是否暂停
    String error;                // 错误信息
}
```

---

## 六、健壮性设计

### 6.1 消息可靠传递

- 所有队列和 Exchange 声明为 `durable`，消息投递模式 `persistent`
- 执行器手动确认（manual ack），只在节点执行成功 + 数据库更新后才 ACK
- 失败后不重新入队（避免死循环），进入死信队列（DLQ）

### 6.2 实例恢复与幂等

- Docker 重启 / 执行器崩溃 → 未 ACK 消息重新投递
- 执行前先查 `node_executions` 表：如果已有成功记录，跳过该节点
- 保证：不重复执行已完成节点，不遗漏未执行节点

### 6.3 乐观锁

- 实例状态更新检查 `lock_version`
- 两个执行器同时更新同一实例 → 一个失败，重新加载后重试

### 6.4 心跳与超时

- 执行器定期更新实例 `last_heartbeat`
- 心跳超时由监控系统报警
- 等待事件节点必须配置超时，超时后通过延迟队列触发超时分支

### 6.5 重试与死信

- 节点失败按配置重试策略重试
- 重试耗尽：实例标记 `failed`，错误写入 `error_log`
- 原始消息进入死信队列，可配置人工处理或延迟重试

### 6.6 补偿机制（Saga）

- 工作流中途失败时，已执行成功的节点逆序调用 `compensate` 方法回滚
- 补偿本身也可能失败，最终需要人工介入

---

## 七、MCP 集成 —— 三重角色

### 7.1 角色一：工作流引擎作为 MCP Client

工作流节点通过 `mcp-tool` 类型调用任何已注册 MCP Server 的工具。

- MCP Client Manager 管理连接池（支持 stdio 子进程、HTTP-SSE）
- 自动健康检查、重连
- 工具/资源列表缓存供编辑器查询
- 用户在编辑器中选择 MCP Server → 自动获取工具 Schema → 动态生成配置表单

### 7.2 角色二：工作流引擎作为 MCP Server

引擎内置 MCP Server，通过 SSE 端点暴露给外部 AI。

**Tools:**
- `list_workflows` / `get_workflow` / `create_workflow` / `update_workflow`
- `trigger_workflow` / `cancel_instance` / `resume_instance`
- `get_instance` / `get_instance_context` / `list_instances`
- `list_node_types` / `list_mcp_tools`

**Resources:** `workflow://list`, `workflow://{id}/definition`, `workflow://instances/{id}`, 等

### 7.3 角色三：AI 节点通过 MCP 标准化模型调用

AI 节点（ai-task, ai-classify, ai-translate）不再硬编码 API，而是通过 MCP 协议连接到 LLM MCP Server。模型后端可随时切换，无需修改节点配置。

---

## 八、前端编辑器

### 8.1 三态合一画布

**设计态**：拖拽节点、连线、配置属性。节点库按业务分类。MCP 工具面板动态获取已注册 MCP 工具。支持自动布局、流程校验、版本历史。

**运行态**：同一画布实时展示实例执行状态。当前节点高亮，已完成绿色，失败红色，执行中黄色，暂停蓝色。点击节点查看输入输出。支持实时干预：暂停、跳过、修改上下文。

**调试态**：注入模拟数据，逐步执行。每个节点展示输入输出，可手动修改后继续。支持时间旅行调试（回退到历史节点，修改上下文后继续模拟）。支持实例重放（回放历史实例的完整执行过程）。

### 8.2 嵌入方案

- **Strapi**：Plugin，使用 `@strapi/design-system`，完全融入管理面板
- **React 自研系统**：`@pulse/workflow-editor` npm 包，直接 import 组件
- **Vue/Angular 等**：Web Component 包装，`<workflow-editor>` 自定义元素

### 8.3 核心组件

编辑器核心逻辑抽象为独立 npm 包，包含：
- 画布组件（React Flow 封装）
- 节点渲染组件（按 type 映射）
- 属性面板（JSON Schema 驱动）
- 数据转换函数（画布数据 ↔ 引擎格式）

---

## 九、权限模型

### 9.1 设计态

Strapi RBAC 两个角色：
- **Workflow Designer**：CRUD 工作流定义，查看所有实例
- **Workflow Viewer**：只读定义和实例

### 9.2 节点级

节点配置中可增加 `required_permissions`，执行时校验服务账号权限。编辑器根据角色限制可用节点类型。

### 9.3 实例数据脱敏

Strapi API 层对实例 `context` 字段根据角色脱敏。

### 9.4 执行时

引擎使用独立服务账号（Strapi API Token），拥有操作所需数据权限。`context.trigger_user` 仅用于审计日志。

---

## 十、可观测性

### 10.1 指标

通过 Micrometer 暴露 Prometheus 端点：
- 实例执行速率、节点耗时分布（按类型）、失败率
- 重试次数、队列积压深度、执行器心跳状态

### 10.2 审计

每条 `node_executions` 记录完整输入、输出、时间戳。配合 `error_log` 追溯任意实例完整执行过程。

### 10.3 画布热力图

编辑器中叠加展示：节点失败率、分支执行频率、节点平均耗时。

---

## 十一、仓库结构

```
# 仓库 1: pulse-platform
pulse-platform/
├── strapi/                          # Strapi 5 应用
│   ├── src/
│   │   ├── api/                     # Content-Type 定义
│   │   │   ├── workflow/
│   │   │   ├── workflow-instance/
│   │   │   ├── node-execution/
│   │   │   ├── mcp-server-registry/
│   │   │   ├── node-type/
│   │   │   └── event-definition/
│   │   ├── plugins/
│   │   │   └── workflow-editor/     # Strapi Plugin（引用共享组件）
│   │   └── extensions/              # 生命周期钩子
│   └── config/
├── packages/
│   └── workflow-editor/             # React 编辑器核心（npm 包）
│       ├── src/
│       │   ├── components/          # 画布、节点、属性面板
│       │   ├── web-component.ts     # Web Component 入口
│       │   └── index.ts             # React 组件导出
│       └── package.json
└── docker-compose.yml

# 仓库 2: pulse-engine
pulse-engine/
├── core/                            # 公共模型、NodeHandler 接口
├── eventbus/                        # EventBus 模块
├── executor/                        # Executor 模块
├── mcp-client/                      # MCP Client Manager
├── mcp-server/                      # 内置 MCP Server
├── gradle/
├── build.gradle
├── settings.gradle
└── docker-compose.yml
```

---

## 十二、实施阶段

| 阶段 | 内容 | 关键产出 |
|------|------|---------|
| Phase 0 | 项目脚手架 + 基础设施 | Strapi 项目、Micronaut 项目、Docker Compose（PG + RabbitMQ） |
| Phase 1 | Strapi 数据模型 + API | 6 个 Content-Type、RBAC 角色、生命周期钩子 |
| Phase 2 | Engine 核心 | core 模块、Executor（分段执行）、全部 NodeHandler |
| Phase 3 | EventBus + RabbitMQ | EventBus 模块、队列定义、触发匹配、暂停/恢复、死信 |
| Phase 4 | 前端编辑器 | React Flow 画布、三态合一、节点库、属性面板、Strapi Plugin |
| Phase 5 | MCP 集成 | MCP Client Manager、MCP Server（内置）、mcp-tool/ai-task 节点 |
| Phase 6 | 健壮性 + 可观测性 | 死信队列、心跳、乐观锁、补偿、Prometheus、审计日志 |

---

## 十三、核心设计决策

1. **与 Strapi 深度绑定**：共享数据库，语义化节点——这是通用引擎做不到的差异化
2. **事件驱动分段执行**：每次执行一个节点后重新入队——保证弹性和容错
3. **直连数据库而非 REST**：消除中间层延迟和单点故障
4. **MCP 三重角色**：让引擎成为 AI 生态中的可编程节点
5. **三态合一画布**：设计、运行、调试同一界面——降低用户认知负担
6. **混合仓库**：Strapi + 前端在一起（JS 生态），Micronaut 引擎独立仓库
7. **全部节点 MVP**：不做删减，一次覆盖完整节点类型体系
