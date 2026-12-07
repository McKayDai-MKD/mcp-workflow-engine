# Pulse wait-event 外部事件 resume 设计

> 日期：2026-08-12
> 状态：已批准（用户 2026-08-12 确认）
> 范围：单元 B' —— wait-event 的「外部事件 resume」路径（补全 S7 的后半段）

## 背景

单元 B 完成了 timer + wait-event 的**超时**路径（延迟消息插件 + `scheduleDelayedResume`）。wait-event 还缺「外部事件到达时恢复实例」这半段：外部系统 POST 事件 → EventBus 匹配 suspended 实例 → 恢复。

## 现状

`WebhookController` 与 `StrapiLifecycleConsumer` 都汇到 `EventTrigger.trigger`，但它**只创建新实例**，从不查 suspended 实例；eventbus 侧无 Instance 查询、`RabbitMQPublisher` 无 resume 方法。

## 设计

### 1. eventbus `RabbitMQPublisher` 加 `sendInstanceResume`

`sendInstanceResume(instanceId, input)` → 发 `{instanceId, input}` JSON 到 `pulse.events`，routing key `instance.resume`（复用 executor 已有 resume 消费者，不新增队列）。

### 2. 新 `WaitingInstanceResumer`（eventbus @Singleton）

`resumeWaitingInstances(eventType, input): Mono<Int>`：
- 查 `SELECT document_id FROM workflow_instances WHERE status='suspended' AND context->>'waiting_for_event' = '$eventType'`
- 对每个实例发 `instance.resume`（input = 事件数据），返回恢复数量。

### 3. 接线 `EventTrigger.trigger`

注入 `WaitingInstanceResumer`，**无论有无匹配触发工作流都**执行 resume（wait-event 等待事件，与 trigger 匹配无关）；用 `extraContext`（过滤 reserved keys）作 resume input；结果加 `resumed_instances` 字段。webhook 与 strapi.lifecycle 两条路径自动获得此能力。

### 4. defer / 简化

- `match_condition`（节点级可选匹配条件）本单元不做，只按 `waiting_for_event`（event_type）匹配，对齐 S7 最小场景。
- resume input = `extraContext`，不额外塞 action（默认走 default 边 = 「事件到达」分支）。

## 测试边界

依赖 DB + broker，无 MockK 无法单测，与 eventbus 现有模式一致；靠编译 + 现有测试不回归兜底。

## 决策记录

1. 复用 executor 的 `instance.resume` 队列，不新增队列消费者。
2. 只按 event_type 匹配，`match_condition` defer。
3. resume input = extraContext（过滤 reserved keys）。
