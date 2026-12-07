# Pulse 项目 Summary 与外部集成指南

> 最后更新：2026-08-13。面向「其他业务系统如何接入 Pulse 工作流」的场景。
> 详细交接见 `docs/HANDOFF.md`，能力审计见 `docs/AUDIT.md`。

---

## 一、项目是什么

Pulse = **Strapi 5 原生、AI 可编排的内容自动化平台**（工作流引擎）。核心是一个可编排的工作流引擎，外加三种使用方式：

1. **Strapi 内使用** —— 内容团队用业务语言（审核/发布/翻译/通知）编排流水线，人在 Strapi UI 点「批准/拒绝/取消」。
2. **智能体动态编排** —— LLM 经 MCP 发现节点 → 编排 → 触发 → 观测状态。
3. **API 给三方调用** —— 全链路走 MCP Streamable HTTP，任何 MCP 客户端可接。

当前定位：**能跑通 demo 的 MVP 原型**（18 种节点全真实现、11 场景端到端跑通、人机协作审批打通、统一走 Strapi API）。

---

## 二、组件与端口

| 组件 | 地址 | 说明 |
|---|---|---|
| Strapi Admin | `http://<host>:1337/admin` | 内容管理 + workflow-editor 插件（Design/Runs 页） |
| Strapi Content-API | `http://<host>:1337/api` | 常规 REST，content-type CRUD |
| MCP Server | `http://<host>:8091/mcp` | MCP Streamable HTTP，10 个工具 |
| EventBus | `http://<host>:8081` | Webhook 触发入口 `/webhook/{eventType}` |
| Executor | 无 HTTP | RabbitMQ 消费者，真正执行节点 |
| RabbitMQ | `:5672`（管理台 `:15672`） | 事件/队列中转 |
| PostgreSQL | `:5432` | 数据存储 |

```
[业务系统] ──(MCP/HTTP)──▶ [MCP Server:8091] ──▶ [Strapi:1337] ──▶ [RabbitMQ] ──▶ [Executor] ──▶ 执行业务操作
[业务系统] ──(webhook)──▶ [EventBus:8081] ──▶ [RabbitMQ] ──▶ [Executor]
[业务系统] ──(写 Strapi 内容)──▶ [Strapi lifecycle] ──▶ [RabbitMQ] ──▶ [EventBus] ──▶ [Executor]
```

---

## 三、集成方式总览

| 方式 | 入口 | 触发时机 | 适合场景 |
|---|---|---|---|
| ① MCP Streamable HTTP | `:8091/mcp` | 程序化调用工具 | LLM 智能体 / 需要编排+观测的第三方系统 |
| ② Webhook 触发 | `:8081/webhook/{event}` | 外部系统主动 POST | 事件驱动的下游系统 |
| ③ Strapi 生命周期 | 写 `:1337/api/*` | 内容 create/update/delete | 内容驱动的业务（审核/发布） |
| ④ 内容原生审批（新） | `:1337/api/workflow-editor/*` | 手动「发起」+ 反查/批准 | 在内容条目页做人机协作 |
| ⑤ 工作流反调业务系统 | 节点内配置 | 工作流执行到该节点 | 让工作流主动调你的 API |

---

## 四、集成方式详解

### ① MCP Streamable HTTP（最通用）

MCP Server 暴露 10 个工具，任何 MCP 客户端（Claude、自研 agent）都可发现并编排工作流。

**端点**：`http://<host>:8091/mcp`（Streamable HTTP，POST JSON-RPC 风格）。

**工具清单**：

| 工具 | 作用 |
|---|---|
| `list_node_types` | 列出 18 种节点 + 各自的 config schema |
| `create_workflow` | 编排并持久化一个工作流（落库到 Strapi，可见可编辑） |
| `list_workflows` / `get_workflow` | 查工作流定义 |
| `trigger_workflow` | 按 key 触发一次执行 |
| `get_instance` / `list_instances` | 观测执行状态 |
| `list_executions` | 看每个节点的执行进度 |
| `resume_instance` / `cancel_instance` | 人工审批通过/取消挂起实例 |

**典型编排脚本**（伪代码）：
```python
# 任意 MCP 客户端连 :8091/mcp
nodes = mcp.list_node_types()          # 发现能力
wf = mcp.create_workflow(
    name="订单审核",
    nodes=[start → condition(金额>1000) → user-task(审批) → notification → end],
    edges=[...]
)
inst = mcp.trigger_workflow("order-review", {"amount": 5000})
# 轮询观测
while mcp.get_instance(inst)["status"] not in ("completed", "failed"):
    sleep(1)
```

---

### ② Webhook 触发

外部系统主动 POST 一个事件，匹配到的工作流立即执行。

**端点**：`POST http://<host>:8081/webhook/{eventType}`，body 为任意 JSON。

**工作流侧配置**：`trigger_config = { "type": "webhook", "event": "<eventType>" }`

**示例**：
```bash
# 外部系统：订单支付完成，触发工作流
curl -X POST http://<host>:8081/webhook/order.paid \
  -H 'Content-Type: application/json' \
  -d '{"content_type": "api::order.order", "entity": {"documentId": "abc", "amount": 5000}, "channel": "alipay"}'
```
- body 里除 `content_type`/`entity` 外的字段会成为工作流 context，可在节点里用 `{{channel}}` 插值。
- 匹配规则：`trigger_config.event == <eventType>`（且若 body 带 `content_type`，则 `trigger_config.content_type` 也要相等）。

---

### ③ Strapi 生命周期触发

任何 `api::*` 内容的 create/update/delete 都会自动广播事件，绑定到该内容类型的工作流自动触发。**适合「内容驱动」的流程**（发布审核、联动更新）。

**工作流侧配置**：`trigger_config = { "type": "strapi-lifecycle", "event": "<singularName>.created|updated|deleted", "content_type": "api::xxx.xxx" }`

**示例**：
```json
{ "type": "strapi-lifecycle", "event": "article.created", "content_type": "api::article.article" }
```
- 外部系统只需正常写 Strapi 内容（`POST /api/articles`），工作流即自动跑起来。
- ⚠️ `event` 的命名是 `{singularName}.{created|updated|deleted}`（如 `article.created`）。

---

### ④ 内容原生审批（本次新增）

让「发起审核」和「批准/拒绝/取消」直接落在**具体内容条目**上，而不是去独立的 workflow-editor 页。

**端点**（都在 Strapi `:1337`）：

| 方法 | 路径 | 作用 |
|---|---|---|
| POST | `/api/workflow-editor/workflow-instances/trigger` | 手动发起：`{contentType, documentId}` |
| GET | `/api/workflow-editor/instances/by-entity?contentType=&documentId=` | 反查该内容的挂起/运行中实例 |
| POST | `/api/workflow-editor/instances/{instanceId}/resume` | 批准/拒绝：`{action: "approve"\|"reject"}` |
| POST | `/api/workflow-editor/instances/{instanceId}/cancel` | 取消 |

**UI 侧**：已在 content-manager 编辑页注入「Pulse 工作流」面板（demo 仅对 `api::article.article` 生效），有挂起实例显示 批准/拒绝/取消，否则显示「发起审核」。

**外部系统集成**（不走 UI，纯 API）：
```bash
# 1. 发起
curl -X POST http://<host>:1337/api/workflow-editor/workflow-instances/trigger \
  -H 'Content-Type: application/json' \
  -d '{"contentType": "api::article.article", "documentId": "abc123"}'

# 2. 反查有没有待审批
curl 'http://<host>:1337/api/workflow-editor/instances/by-entity?contentType=api::article.article&documentId=abc123'

# 3. 批准
curl -X POST http://<host>:1337/api/workflow-editor/instances/{instanceId}/resume \
  -H 'Content-Type: application/json' -d '{"action": "approve"}'
```

**配套工作流**（手动触发，`content.submit` 事件）：
```json
{
  "trigger_config": {"type": "manual", "event": "content.submit", "content_type": "api::article.article"},
  "nodes": [
    {"id": "start", "type": "start"},
    {"id": "approval", "type": "user-task", "config": {"actions": ["approve", "reject"]}},
    {"id": "mark_ok", "type": "strapi-entity", "config": {"operation": "update", "content_type": "articles", "entity_id": "{{entity.documentId}}", "fields": {"review_status": "approved"}}},
    {"id": "publish", "type": "strapi-entity", "config": {"operation": "publish", "content_type": "articles", "entity_id": "{{entity.documentId}}"}},
    {"id": "mark_rej", "type": "strapi-entity", "config": {"operation": "update", "content_type": "articles", "entity_id": "{{entity.documentId}}", "fields": {"review_status": "rejected"}}}
  ],
  "edges": [
    {"source": "start", "target": "approval"},
    {"source": "approval", "target": "mark_ok", "condition": "approve"},
    {"source": "approval", "target": "mark_rej", "condition": "reject"},
    {"source": "mark_ok", "target": "publish"}
  ]
}
```

---

### ⑤ 工作流反调业务系统（节点内）

工作流执行到某个节点时，主动调你的系统：

- **`strapi-entity` 节点**：对任意 Strapi 内容类型做 CRUD/publish/unpublish。
  - ⚠️ `config.content_type` 要传**复数名**（`articles`），不是 UID（`api::article.article`）。
  - `entity_id` 用 `{{entity.documentId}}` 指代触发的那条内容。
- **`webhook` 节点**：发 HTTP 到你指定的 URL（支持 body/header 插值、response 回写）。
- **`notification` 节点**：模板插值 + 结构化记录（真实 email/sms 投递延后）。

---

## 五、关键约定与坑

1. **`trigger_config` 里 `content_type` 必须用 snake_case**（不是 `contentType`），否则匹配不到。
2. **`strapi-entity` 节点的 `content_type` 必须用复数名**（`articles`）。
3. **`trigger_config.event` 要精确相等**；手动「发起」与生命周期自动触发目前互斥（一个工作流只有一套 trigger_config）。
4. **实体身份统一用 `documentId`**（Strapi 5 规范）。
5. **鉴权裸奔**：content-api 和 workflow-editor 路由目前 `auth:false`（demo 阶段），产品化需加 admin JWT + RBAC。
6. 触发是异步的：POST 发起后，实例经 RabbitMQ → EventBus → Executor，**有几秒延迟**，观测端要轮询。

---

## 六、当前限制（商用前须知）

- ❌ 乐观锁、崩溃恢复真验证、DLQ 告警未做
- ❌ RBAC（`assignee_role`）未生效、content-api 无鉴权
- ❌ Saga 补偿、SSE 流式推送（还是轮询）、监控告警
- ⚠️ 前端 design 态彻底整合、调试回放（S19）未做
- ⚠️ 走 API 后引擎每个节点多次 HTTP 往返，性能未压测

> 下一步（路线图）：阶段 0 产品假设验证（拿 demo 找 5~10 个真实 Strapi 用户访谈）→ 阶段 1 MVP 硬化 → 阶段 2 Beta → 阶段 3 GA。
