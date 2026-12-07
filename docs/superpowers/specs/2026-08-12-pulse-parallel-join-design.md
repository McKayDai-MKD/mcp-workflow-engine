# Pulse 并行分支与汇聚 (Parallel/Join) 设计文档

> 状态：已评审通过（2026-08-12）
> 关联：`2026-08-12-pulse-workflow-engine-design.md` 3.5 节、`2026-08-12-pulse-test-design.md` S3/S4

## 一、目标与范围

在现有「事件驱动分段执行」模型之上，实现 `parallel`（并行分支）与 `join`（汇聚）两类节点的真实语义。

### 1.1 交付范围（P1）

- **Fork**：`parallel` 节点 fan-out 到多个分支（所有出边 target）。
- **Join**：三种汇聚策略 —— ALL / ANY / N。
  - ALL：等待全部分支到达
  - ANY：任一分支到达即继续，并主动取消 + 补偿其余分支
  - N：指定数量分支到达即继续（`n` 由 config 指定），取消 + 补偿其余
- 分支可以是**单节点**（S3/S4 场景：`parallel → [A,B,C] → join`）或**多节点路径**。

### 1.2 明确不做（留到 P2）

- 真并发：分支**不**发独立 RabbitMQ 消息、不在多 executor 上并行跑。沿用「逻辑 fan-out」——所有活跃分支节点放在 `current_node_ids`，在单次 `processStep` 循环里顺序执行。
- 多节点分支的「回滚整条已执行路径」：P1 **不**在取消时回滚分支已执行的历史节点。`compensate()` 钩子在跳过未执行节点前被调用，但该节点尚未执行，故为 no-op —— 仅为 P2 铺路（届时才对已执行节点做真正补偿）。

## 二、设计决策

| 决策 | 结论 | 理由 |
|------|------|------|
| 并发模型 | 逻辑 fan-out（循环顺序执行） | 不动执行循环，改动小、风险低；fork/join 语义在循环内正确成立 |
| 汇聚策略 | ALL + ANY + N | 对齐测试设计 S3(P0)/S4(P1) + 设计文档 3.5 |
| ANY 取消语义 | 主动取消 + 补偿 | 调用 `compensate()` 撤销已执行节点副作用，而非静默丢弃 |
| 分支数来源 | 从 join 的**入边数量**推导 | 不依赖编辑器手配数字，改边不会配错 |
| 到达跟踪 | 显式 context 状态（引擎协调） | 取消需要显式知道「谁到了、谁没到」，不能从 node_executions 反推 |

## 三、机制设计

### 3.1 Fork（并行分支）

`WorkflowEngine.findNextNodes(definition, currentNodeId, nextLabel)` 增加一条规则：

- 若 `currentNodeId` 对应节点 `type == "parallel"`，返回**所有出边 target**（fan-out）。
- 其余节点沿用现有单边选择逻辑（condition 边 / 无 label 边 / 单出边）。

`ParallelHandler` 保持 no-op（它是 fan-out 标记点，实际分流在引擎层完成）。

### 3.2 Join（汇聚）

#### 状态模型

实例 `context` 中新增两个键（由引擎维护，随 `updateContext` merge 持久化）：

```json
{
  "_join_arrivals": { "<joinNodeId>": ["<已到达的源节点id>", "..."] },
  "_join_fired": ["<已触发过的joinNodeId>", "..."]
}
```

- `_join_arrivals`：记录哪些分支尾巴（join 的入边 source）已经到达该 join，按源节点去重。
- `_join_fired`：记录已触发过的 join，防止重复触发。

#### 触发判定

在 `processStep` 循环内，当某节点完成、且其 next 是 `join` 类型节点时：

1. 将当前完成节点记入 `_join_arrivals[J]`（去重）。
2. `total` = J 的入边数量（从 `definition.edges` 推导）。
3. 按策略比较 `arrived.size`：
   - ALL：`arrived.size >= total`
   - ANY：`arrived.size >= 1`
   - N：`arrived.size >= n`
4. 满足 → 把 J 加入下一节点；不满足 → 不加（等待其余分支）。

循环模型下：ALL 在最后一个分支完成时触发，ANY 在第一个分支完成时触发。

### 3.3 取消 + 补偿（ANY / N）

当 join 以 ANY 或 N 策略触发、且仍有分支未到达时：

1. 标记未到达分支的**当前在途节点**（在 `current_node_ids` 中、即将执行）为已取消，循环跳过。
2. 对每个被取消的在途节点调用 `compensate()`（`NodeHandler` SPI 已有，默认空实现）。P1 下该节点尚未执行，故为 no-op，但钩子已接入。
3. 将取消的分支节点 id 记入 `_cancelled_branches` 供审计。

## 四、组件改动

| 组件 | 改动 |
|------|------|
| `WorkflowEngine.findNextNodes` | 增加 parallel fan-out（返回所有出边 target） |
| 新增 `ForkJoinCoordinator` | 封装 join 到达判定 / 触发 / 取消逻辑（纯函数，可单测） |
| `InstanceConsumer.processStep` | 检测 next 是 join → 调 coordinator；维护 cancelled 集合跳过；调用 compensate |
| `ParallelHandler` | 保持 no-op |
| `JoinHandler` | 触发后产出 output（`strategy`、`arrived` 等） |
| `InstanceRepository` | 复用现有 `updateContext`（merge 语义已支持） |

## 五、测试计划

- **单测 `ForkJoinCoordinatorTest`**：ALL/ANY/N 的到达→触发判定、去重、取消集合、防重复触发。
- **单测 `JoinHandlerTest`**（对齐测试设计 S3/S4）：
  - ALL 分支数 3，已到达 2 → 不触发
  - ALL 分支数 3，已到达 3 → 触发，next=default
  - ANY 分支数 3，已到达 1 → 触发
  - N=2 分支数 3，已到达 2 → 触发
- **集成 `ParallelJoinIntegrationTest`**：单节点分支的 ALL/ANY 端到端（循环模型下用确定性顺序代替 CountDownLatch）。

## 六、风险与边界

- **ANY/N 的取消在循环模型下是「顺序第一个胜出」**：分支按 `current_node_ids` 顺序执行，ANY 语义正确（任一到达即触发+取消其余），但「哪个分支胜出」是确定性的，非真实墙钟竞速。真实并发留到 P2。
- **嵌套 fork-join / 多 fork 汇聚同一 join** 不在 P1 范围。
- **崩溃恢复**：`_join_arrivals` / `_join_fired` 存于 context，随实例持久化，崩溃后可续算；幂等跳过依赖现有 `findCompleted` 机制。

### 已知限制（实现后评审确认，留待 P2）

1. **手动节点分支 + join 未接线**：`handleInstanceResume` 恢复手动节点时直接 `findNextNodes` 推进，不经过 `ForkJoinCoordinator`。若并行分支里是 user-task 等手动节点，resume 时不会登记到达，join 不会正确汇聚。当前 S3/S4 场景用的是自动节点，不受影响。
2. **多节点分支的取消不持久化**：`cancelledNodeIds` 是单次 `processStep` 的局部集合，未写回 context。多节点分支被 ANY/N 取消后，已进入 `allNextNodes` 的后续节点仍会执行（副作用泄漏）。单节点分支不受影响（分支节点都在当前批次内）。
3. **`_cancelled_branches` 审计键未实现**：设计 3.3 节提到的取消分支审计记录未落地（`JoinState` 只存 `arrivals` + `fired`）。
4. **`compensateNode` 用的是过时 context**：传入的是 step 开始前的快照，未含本步输出。P1 下 `compensate` 是 no-op，无影响。
5. **`n` 解析脆弱**：`config["n"]` 若为字符串会静默回退到 `total`；`n > total` 会永远不触发（死锁），无校验/钳制。
