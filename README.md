# MCP Workflow Engine

> A workflow engine that an LLM can discover, compose and run — not just a drag-and-drop canvas.

A Micronaut (Kotlin) workflow engine with a Strapi 5 front end. Every node is exposed over MCP, so a
model can list what exists, build a pipeline, fire it, and watch it run — while humans approve the
steps that matter from the CMS admin.

用 Kotlin 写的工作流引擎，节点全部通过 MCP 暴露：模型可以先问「你能做什么」，再自己拼一条流水线、
触发、观测。需要人拍板的那一步，审批按钮就在 Strapi 后台。

## 它解决什么

内容团队和自动化工具之间有一道断层：流程写在人的脑子里，执行靠手动复制粘贴；而 AI 想代劳时，
又不知道这套系统有哪些动作、参数长什么样。

这个引擎做两件事：

- **把流程变成数据** —— 节点、连线、参数存进 CMS，人可以拖拽编辑，机器可以读
- **把能力暴露成 MCP 工具** —— 模型用 `list_node_types` 发现节点、用 `create_workflow` 拼流程，
  不需要预先写死每一种组合

## 界面

<img src="assets/screenshot-editor.png" width="900" alt="Workflow editor">

`Article 审核流程 v2` —— 开始 → 人工审批 → 两条分支：批准走「发布」到完成，拒绝走「已退回」。
节点可拖拽增删，右侧是属性面板，图上每个节点在引擎里对应一个 handler。

<img src="assets/screenshot-admin.png" width="900" alt="Strapi admin">

Strapi 后台是唯一的数据入口：workflow / workflow-instance / node-execution / node-type 都是
content-type，人和模型看到的是同一份真相。

## 三种用法

| 谁 | 怎么用 |
|---|---|
| **内容团队** | 在 Strapi 后台拖节点：审核 → 翻译 → 发布 → 通知；走到人工节点时弹「批准 / 拒绝 / 取消」 |
| **AI 智能体** | 经 MCP 发现节点 → 编排 → 触发 → 观测，全程无需人写代码 |
| **三方系统** | 通过 MCP Streamable HTTP 调用，或直接打 REST 接口 |

## 节点

19 种处理器，覆盖三类：

**流程控制** — `start` `end` `condition` `parallel` `join` `subworkflow` `timer` `wait-event` `webhook`
**人工与通知** — `user-task`（审批） `notification` `content-transform` `strapi-entity`
**AI 与外部工具** — `ai-translate` `ai-classify` `ai-generate` `ai-task` `mcp-tool`

`parallel` 配 `join` 做 Fork-Join，取消时按逆序补偿；`mcp-tool` 可以调任意外部 MCP server，
`mcp-server-registry` 里登记 server 地址即可。

## 一次真实编排

`docs/demo/pulse_demo.py` 里，一个 LLM 智能体（默认 DeepSeek，任何支持 function calling 的模型都行）
通过 MCP 自主完成「订单金额审核」流水线：

```
list_node_types    →  查出可用节点与 config schema
create_workflow    →  start → condition(amount > 1000)
                            ├─ true  → user-task(人工审批) → notification(通知) → end
                            └─ false → notification(小额自动通过)      → end
trigger_workflow   →  触发，input { amount: 5000 }
watch              →  读到 workflow-instance，停在 user-task 等人批
```

人在 Strapi 后台点「批准」，实例继续跑到 end。整个过程模型没有见过任何硬编码的分支逻辑 —— 分支是它
根据 schema 现拼的。

## 架构

<img src="assets/architecture.svg" width="920" alt="architecture">

- **engine/** — Micronaut 4 + Kotlin，五个 Gradle 模块：`core`（模型与 Strapi 客户端）、`eventbus`
  （webhook / cron / RabbitMQ / 事件匹配）、`executor`（节点分发、Fork-Join、子流程、心跳）、
  `mcp-client`、`mcp-server`
- **platform/** — Strapi 5 应用（7 个 content-type）+ `@pulse/workflow-editor` React Flow 编辑器
- **docs/** — 交接文档、类图、集成说明、11 份设计/实现计划、可跑的 demo

引擎与 CMS 之间全部走 Strapi API，不直连数据库。这样 MCP、executor、eventbus 三者对数据的一致性
只有一个真相来源。

> 完整部署顺序（编辑器要先 build）、密钥清单与排错见 **[docs/SELF-HOST.md](docs/SELF-HOST.md)**。

## 快速开始

### 引擎

```bash
cd engine
./gradlew build          # JDK 17+，Gradle wrapper 自带
```

单模块测试：

```bash
./gradlew :executor:test
./gradlew :eventbus:test
```

### 平台

```bash
cd platform/strapi
cp .env.example .env     # 填数据库与密钥
npm install
npm run develop          # Strapi :1337
```

### 跑一次端到端 demo

```bash
cd docs/demo
pip install -r requirements.txt
python engine_demo.py    # 11 个场景，覆盖分支/并行/审批/失败重试
```

## 仓库结构

```
.
├── engine/           # Micronaut 工作流引擎（Kotlin / Java 17）
│   ├── core/         # 模型、Strapi 客户端、配置
│   ├── eventbus/     # 事件触发：webhook / cron / RabbitMQ
│   ├── executor/     # 节点执行：19 种 handler + Fork-Join + 子流程
│   ├── mcp-client/   # 调外部 MCP server
│   └── mcp-server/   # 把引擎能力暴露成 MCP 工具
├── platform/         # Strapi 5 应用 + workflow-editor 插件
└── docs/             # 交接 / 类图 / 设计 / demo
```

## 状态

> **能跑通 demo 的 MVP 原型，不能商用。**

已经做到的：19 种节点全部实现、11 个 demo 场景端到端通过、人工审批 UI 在真机验证过、并行取消补偿、
失败重试兜底、30 个测试文件。

还没做的：生产环境验证、CI、数据库迁移机制（content-type 改动靠手工）、多租户。

如果你要的是「开箱即用的 n8n」，这个不合适。如果你在找一个**能被 LLM 自己编排**的工作流内核，
或者想看 MCP 在真实业务里怎么落地，这个仓库有参考价值。

## License

MIT — see [LICENSE](LICENSE).
