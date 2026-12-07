# Pulse 产品 demo：LLM 智能体经 MCP 动态编排工作流

`pulse_demo.py` 用一个真实 LLM 智能体（默认 DeepSeek，任何支持 function calling 的模型均可）通过
**MCP 协议**驱动 Pulse 工作流平台，端到端验证产品的三个核心场景。

## 它演示了什么

一次运行里，智能体自主完成：

```
list_node_types      → 发现可用节点 + config schema
create_workflow      → 动态编排「订单金额审核」流水线
                       （start → condition(amount>1000) → user-task 人工审批 → notification 通知买家 → end
                         / false 分支 → notification 小额自动通过 → end）
trigger_workflow     → 触发（input {amount:5000}）
get_instance         → 观测到实例 suspended（停人工审批，人机协作）
resume_instance      → 模拟人工「通过」
get_instance         → 观测到实例 completed
```

对应产品三场景：

| 场景 | 验证点 |
|------|--------|
| 1. Strapi 内使用 | 智能体拼出的工作流**持久化落库、在 Strapi 中可见可编辑**（`published`） |
| 2. 智能体动态编排 + invoke + 持续反馈 | 全程 MCP：发现节点 → 编排 → 触发 → 轮询状态直到终态 |
| 3. API 给三方调用 | 全链路走 MCP Streamable HTTP（`http://localhost:8091/mcp`），与任何 MCP client 兼容 |

## 前置条件

1. **MCP Server** 已启动（端口 8091，Streamable HTTP）：
   ```bash
   cd codes/pulse-engine && JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :mcp-server:run
   ```
2. **引擎 executor + eventbus** 在跑（消费 RabbitMQ，真实执行节点）。
3. **LLM API key**：脚本读 `ANTHROPIC_AUTH_TOKEN`，默认走 DeepSeek
   （`https://api.deepseek.com`，模型 `deepseek-v4-pro`）。换 Claude/GPT 只需改 `deepseek()` 函数。

## 运行

```bash
python3 docs/demo/pulse_demo.py
```

输出即验证素材：打印 agent 每次思考 + 每次工具调用 + 最终执行总结。

---

# Pulse 引擎能力 demo：确定性编排复杂工作流

`engine_demo.py` 与 `pulse_demo.py` 互补：前者演示「LLM 智能体**动态**编排」，后者演示
「引擎复杂能力**真的能跑**」。它用固定结构直接构造 workflow（不经 LLM agent，确定性强），
逐个验证引擎的高级编排能力。

## 它演示了什么（10 个场景，复杂度递增）

| # | 场景 | 验证点 |
|---|------|--------|
| 1 | parallel/join 并行汇聚 | parallel fan-out 到多分支 + join(ALL) 汇聚后继续执行 |
| 2 | timer 定时器 | 挂起 → RabbitMQ 延迟交换机 → 自动恢复 |
| 3 | wait-event 等待事件 | 挂起 → 超时恢复 |
| 4 | sub-workflow 子流程 | 父挂起 → 触发子 → 子完成回 resume 父 → 父继续到 end |
| 5 | ai-classify AI 分类 | AI 节点接真实 LLM 返回分类 |
| 6 | content-transform 内容转换 | 字段映射 + 类型转换（string→number/boolean） |
| 7 | AI 家族（translate/generate/task） | 三个 AI 节点链式：翻译→概括→改写 |
| 8 | webhook 调外部 HTTP | 外部调用 + response 回写 |
| 9 | strapi-entity 操作 Strapi 内容 | 引擎调 Strapi content-api 创建实体（产品场景 1 核心） |
| 10 | mcp-tool 调外部 MCP 工具 | 调 stdio MCP server（echo-demo/echo），真实返回 |

**节点覆盖**：引擎 18 种节点类型全部有 demo 佐证，全部真实现。

## 运行

```bash
# webhook 场景（8）需要本地 mock endpoint，另开一个终端：
python3 docs/demo/mock_server.py &

# 跑完整 10 场景：
python3 docs/demo/engine_demo.py
```

前置条件同 `pulse_demo.py`（MCP Server + executor + eventbus；AI 场景 5/7 需 `ANTHROPIC_AUTH_TOKEN`）。
