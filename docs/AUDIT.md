# Pulse 需求实现审计报告

> **审计日期**：2026-08-12
> **审计方法**：逐行阅读引擎源码（18 个 NodeHandler、EventBus、Executor、健壮性相关代码），对照两份需求文档：
> - `docs/superpowers/specs/2026-08-12-pulse-workflow-engine-design.md`（设计文档）
> - `docs/superpowers/specs/2026-08-12-pulse-test-design.md`（38 个测试场景 S1-S38）
>
> **结论**：核心执行链（线性/条件/并行/汇聚/暂停恢复 + 生命周期/Webhook 触发）已真实可跑；但 **6 个节点类型 + 大部分健壮性特性 + Cron 触发**仍是占位或"方法存在但从未被调用"。MCP 相关按约定暂停。

## 状态分类说明

| 标记 | 含义 |
|------|------|
| ✅ 真实 | 代码真正执行了该功能 |
| ⚠️ 半成品 | 部分逻辑存在，但关键环节缺失 |
| 🧱 占位 | 返回硬编码/存根结果，未做真实工作 |
| 🔌 未接线 | 方法/字段已定义，但从无代码调用它 |

---

## 一、节点类型（18 个 NodeHandler）

| 节点 | 状态 | 实际情况 | 对应场景 |
|------|------|----------|----------|
| start | ✅ | 入口，返回 success | S1 |
| end | ✅ | 出口 | S1 |
| condition | ✅ | 表达式求值（`>` `<` `==` `!=`，简单场景） | S2 |
| parallel | ✅ | fan-out 所有出边（本次实现） | S3/S4 |
| join | ✅ | ALL/ANY/N 汇聚（本次实现） | S3/S4 |
| ai-task | ✅ | 接 Claude（本次实现） | — |
| ai-classify | ✅ | 接 Claude（本次实现） | — |
| ai-translate | ✅ | 接 Claude（本次实现） | — |
| ai-content-generate | ✅ | 接 Claude（本次实现） | — |
| user-task | ✅ | suspend + resume 闭环 | S6 |
| content-transform | ✅ | 字段映射 + 格式转换(string/number/boolean/json) + default 兜底 | — |
| wait-event | ✅ | suspend + 超时(延迟消息插件) + 外部事件 resume | S7/S29 |
| sub-workflow | ✅ | 父子实例编排（建子实例/挂起父/子完成恢复父） | S5 |
| strapi-entity | ✅ | REST API CRUD（create/update/delete/publish/unpublish，STRAPI_URL/TOKEN） | 设计 5.2 |
| notification | ✅ | 模板插值 + 结构化记录（真实投递 email/sms defer） | 设计 5.4 |
| webhook | ✅ | 真发 HTTP（url/body/header 插值、response_mapping、非2xx fail） | 设计 5.5 |
| timer | ✅ | suspend + 延迟恢复（需 rabbitmq_delayed_message_exchange 插件） | S29 |
| mcp-tool | 🧱 | 返回 "MCP integration pending"（MCP 已暂停） | S24 |

> 合计：17 ✅ + 1 🧱（仅 mcp-tool，MCP 暂停）

---

## 二、触发机制（S10-S13）

| 触发 | 状态 | 说明 |
|------|------|------|
| Strapi 生命周期 (S10) | ✅ | `lifecycle-hooks.ts` → RabbitMQ `strapi.lifecycle` → EventBus `StrapiLifecycleConsumer`（本次补上消费者） |
| Webhook (S11) | ✅ | `WebhookController` + `EventTrigger` |
| Cron (S12) | ✅ | `CronScheduler` 每 60s 扫描 published cron 工作流，到点建实例（`CronExpression` 最小 5 字段解析） |
| MCP (S13) | 🧱 | MCP Server `trigger_workflow` 返回硬编码（MCP 已暂停） |

---

## 三、健壮性（设计 6.x / S25-S29）

| 功能 | 状态 | 关键证据 |
|------|------|----------|
| 幂等执行 (S9) | ✅ | `processStep` 节点成功后补 `record()`，`findCompleted` 生效，崩溃重投不重复执行 |
| 重试 (S8) | ✅ | 失败节点按 `retry_count` 重试（上限 3），耗尽后走 DLQ |
| 死信队列 (S27) | ✅ | `sendToDLQ()` 接线 + DLQ 队列 `pulse.instance.dlq` 声明/绑定 |
| 心跳 (S28) | ⚠️ | `HeartbeatScheduler` 每 30s 更新 RUNNING 实例心跳；无 stale 检测/告警 |
| 乐观锁冲突检测 (S26) | ⚠️ | `lock_version + 1` 递增但 SQL 无 `WHERE lock_version = ?`（单 executor 下延后） |
| 补偿/Saga (6.6) | ⚠️ | `compensateNode()` 仅并行取消时调用；逆序回滚未实现（延后） |

---

## 四、MCP 集成（S21-S24，已按约定暂停）

| 项 | 状态 |
|----|------|
| MCP Client Manager | ✅ stdio 传输已实现（官方 SDK，本次） |
| MCP Client http-sse 传输 | 🧱 占位 |
| MCP Server 工具对接真实 DB | 🧱 工具返回硬编码 |
| mcp-tool 节点接 MCP Client | 🧱 占位 |
| AI 节点通过 MCP 标准化调用 | 已改为直接走 Anthropic SDK（不绕 MCP） |

---

## 五、前端编辑器（S14-S20、S33-S38）

| 功能 | 状态 |
|------|------|
| 设计态基础画布（拖拽/连线/属性面板/保存/加载） | ✅ |
| 运行态实时监控 (S18) | 🧱 无对应组件 |
| 调试态回放 (S19) | 🧱 无对应组件 |
| 实例详情/执行路径高亮 (S34/S35) | 🧱 无对应组件 |
| 执行历史时间线 (S36) | ⚠️ 有 `ExecutionTimeline.test` 但组件缺失 |
| 实时干预（暂停/跳过/改上下文）(S37) | 🧱 无对应组件 |
| 运行统计 (S38) | ⚠️ 有 `WorkflowStats.test` 但组件缺失 |

---

## 六、数据模型 / 基础设施

| 项 | 状态 |
|----|------|
| 6 个 Content-Type（Workflow/Instance/NodeExecution/MCPServerRegistry/NodeType/EventDefinition） | ✅ |
| Strapi ↔ Engine 共享 PostgreSQL、Engine 直连（R2DBC） | ✅ |
| RabbitMQ 队列（instance.start / node.execute / instance.resume） | ✅ |
| RBAC（Designer/Viewer） + 17 节点种子 | ✅ |
| 数据脱敏 (S32) | 🧱 未实现 |

---

## 七、后续建议（按优先级）

### 已完成（2026-08-12 session）
- 幂等执行 (S9)、6 个占位节点（sub-workflow / strapi-entity / notification / webhook / timer / content-transform / wait-event）、重试 + 死信队列 (S8/S27)、心跳调度 (S28)、Cron 触发 (S12)。

### 剩余
1. **乐观锁冲突检测 (S26)** + **Saga 补偿 (6.6)**（单 executor 下价值有限，延后）。
2. **rabbitmq_delayed_message_exchange 插件安装**（timer/wait-event 延迟恢复的前置）。
3. **前端三态合一** + 实例详情/干预/统计 (S18/S19/S33-S38)。
4. **MCP 恢复**：mcp-tool 节点、MCP Server 接真实 DB、http-sse 传输。

---

*本文档由代码逐行审计生成，可作为后续排期的依据。*
