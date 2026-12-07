# Pulse 延迟执行节点设计（timer + wait-event 超时）

> 日期：2026-08-12
> 状态：已批准（用户 2026-08-12 确认）
> 范围：单元 B —— timer 节点 + wait-event 的超时路径（延迟恢复机制）
> 依赖：RabbitMQ `rabbitmq_delayed_message_exchange` 插件

## 背景

`docs/AUDIT.md` 标记 timer（🧱 占位）只记 `delay_seconds` 不实际延迟；wait-event（⚠️ 半成品）只 suspend + 记 `waiting_for_event`，无超时消息/延迟队列。本设计用 RabbitMQ 延迟消息插件打通「延迟后恢复执行」。

## 1. 延迟交换机（核心机制）

- 新增 `x-delayed-message` 交换机 `pulse.delayed`（参数 `x-delayed-type: direct`），绑定到**已有的** `pulse.instance.resume` 队列。
- 「立即 resume」（审批/外部事件）与「延迟 resume」（timer/wait-event 超时）落到同一队列、走同一消费者，不新增队列消费者。
- `RabbitMQPublisher` 新增 `scheduleDelayedResume(instanceId, delaySeconds, input)`：往 `pulse.delayed` 发消息，带 `x-delay` header（毫秒）。
- 交换机声明失败（broker 未装插件）时 log error、不崩溃，线性流程照常。

## 2. 模型扩展（core）

`NodeResult` 加两个可选字段（向后兼容，现有 `suspend()` 调用不受影响）：

- `resumeAfterSeconds: Long? = null` —— suspend 且非空 = 需延迟恢复
- `resumeInput: Map<String, Any?>? = null` —— 延迟恢复时合并进 context 的 input

`NodeResult.suspend(delaySeconds: Long? = null, resumeInput: Map<String, Any?>? = null)` 重载。

## 3. 节点改动

- **TimerHandler**：从「记 delay 后 success」改为 `suspend(delaySeconds = delay)`，resumeInput 空（恢复走 default 边）。
- **WaitEventHandler**：`suspend(delaySeconds = timeout, resumeInput = mapOf("action" to "timeout", "timeout" to true))`，恢复走 timeout 边。

## 4. processStep 接线

- `EngineStepResult.Suspended` 透传 `resumeAfterSeconds` / `resumeInput`。
- 在 `shouldSuspend` 分支（`updateStatus(SUSPENDED)` **之后**）调用 `scheduleDelayedResume`，避免「先发消息后置状态」的竞态。

## 5. handleInstanceResume 修正

- **加 SUSPENDED 状态守卫**：只有实例仍在 `SUSPENDED` 才 resume，否则 no-op —— 防「外部事件已提前 resume、超时消息迟到造成二次 resume」。
- **修 node type 硬编码**：原写死 `"user-task"`，改为从 definition 查真实类型（timer/wait-event 的 resume 也走此路径）。

## 6. defer（本单元不做）

wait-event 的「外部事件 resume」（外部 POST 事件 → EventBus 匹配 suspended 实例 → 恢复）是 EventBus 侧独立特性，与延迟机制无关，留到下一单元。本单元只做 timer + wait-event 的**超时**路径。

## 测试边界

- 可单测：TimerHandler / WaitEventHandler（suspend + 字段）、NodeResult 模型。
- 无法无 broker 单测：`scheduleDelayedResume` 的实际延迟投递、processStep 的调度调用（依赖具体 RabbitMQPublisher，无 MockK）。靠编译 + 现有测试不回归兜底；真投递需装了插件的 broker 验证。

## 决策记录

1. 延迟机制 = RabbitMQ 延迟消息插件（用户选定），而非进程内调度器或 TTL+DLX。
2. `handleInstanceResume` 加 SUSPENDED 守卫，防超时迟到二次 resume。
3. 外部事件 resume 本单元 defer，下一单元做。
