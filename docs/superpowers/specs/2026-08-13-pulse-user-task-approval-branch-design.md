# Pulse user-task 审批分支建模修复（设计）

> 日期：2026-08-13
> 状态：已批准（方案 A：出边即审批选项）

## 问题

端到端人工操作验证发现：`user-task` 节点的 `reject` 审批操作被当作 `approve` 处理，走了同一
条「通知买家已通过」路径。

**根因（数据模型不一致）：**

- `node_types` 里 `user-task` 的 `config_schema` 要求审批选项放在 `config.actions`
  （如 `["approve","reject"]`）。
- 引擎 `WorkflowEngine.findNextNodes` 选边时只看**出边的 `condition`/`label`**，从不读
  `config.actions`。
- demo 里 agent 按 schema 把选项塞进 `config.actions`，却只给 user-task 建了一条出边
  （`label="通过"`，无 condition）。于是 `findNextNodes` 的「单边兜底」
  （`outgoingEdges.singleOrNull()`）把任何 action 都导向那条唯一的「通过」边。

## 方案（A：出边即审批选项）

### 语义模型

- user-task 的**每个审批选项 = 一条出边**，出边 `condition`（或 `label`）= 选项值
  （`"approve"` / `"reject"`）。
- 与 `condition` 节点同构：condition 靠 `expression` 输出 `true/false` + 出边 `condition` 匹配；
  user-task 靠 resume 传入的 `action` 值 + 出边 `condition` 匹配。
- `config.actions` **保留但降级**为「合法操作集合」：前端渲染审批按钮 + resume 时校验
  action 合法性，不再承担选边职责。

### 引擎改动（`InstanceConsumer.handleInstanceResume`）

不改通用的 `findNextNodes`（避免影响 condition/parallel/join）。在 resume 循环里对
user-task 做特判：

1. 读取节点 `config.actions`（`List<String>`）。
2. 若节点是 user-task 且 actions 非空：
   - 精确匹配出边 `condition == action || label == action`。
   - **匹配不到 → 标记实例 `failed`**（附 `error_log`：`Invalid approval action '<action>' for
     user-task '<nodeId>' (valid: <actions>)`），不再静默 fallback 单边。
3. 其他节点（timer / wait-event 等）走原 `findNextNodes` 逻辑不变。

### schema 改动（`node_types.user-task.config_schema`）

给 `actions` 属性加 `description`：*「每个操作选项需对应一条出边，出边 condition 等于选项值」*。

### demo 改动（`docs/demo/pulse_demo.py` SYSTEM）

补一句引导：*「建 user-task 审批节点时，为每个操作选项建一条 condition 出边（如 approve→通知
买家、reject→通知驳回）」*。

## 验证

1. 更新 `order-amount-review` 工作流，给 `n_approval` 补一条 `condition="reject"` 的出边。
2. 重跑 `/tmp/human_verify.py`，确认：
   - `approve` → `n_notify_big` → end（不变）
   - `reject` → 走驳回分支（不再是 `n_notify_big`）
   - 传非法 action（如 `"foobar"`）→ 实例 `failed` 且 `error_log` 有明确信息
3. `cancel` / 小额自动通过回归通过。
