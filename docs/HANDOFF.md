# Pulse 项目交接文档（第 4 版）

> 让全新 session 快速理解项目现状并接手。最后更新：2026-08-13。
> **必读**：本文档 + 记忆目录（`~/.claude/projects/-home-mckay-pulse/memory/`，自动加载）。

---

## 零、30 秒速览

Pulse = **Strapi 5 原生、AI 可编排的内容自动化平台**（工作流引擎）。三个场景：

1. **Strapi 内使用** —— 内容团队用业务语言（审核/发布/翻译/通知）编排流水线，人在 Strapi UI 点「批准/拒绝/取消」。
2. **智能体动态编排** —— LLM 经 MCP 发现节点 → 编排 → 触发 → 观测状态。
3. **API 给三方调用** —— 全链路 MCP Streamable HTTP。

**本次 session（第 4 版）核心成果**：
- ✅ **18 种节点类型全部真实现**，`engine_demo.py` 11 场景端到端跑通
- ✅ **人机协作 UI 审批打通**（Strapi 前端点批准/拒绝/取消，Playwright 真实验证）
- ✅ **统一走 Strapi API**（MCP / executor / eventbus 全部不直写数据库）
- ✅ 异常流程兜底（重试→failed）、并行取消补偿（ForkJoin 逆序）
- ✅ `status → execution_status` 改名（Strapi 系统保留字段）

**当前定位：能跑通 demo 的 MVP 原型，不能商用。** 下一步 = 产品验证（见第八节路线图）。

---

## 一、目录结构（不变）

```
./
├── README.md
├── docs/                # 交接/审计/demo/类图/设计文档
│   ├── HANDOFF.md       # 本交接文档
│   └── demo/            # pulse_demo.py + engine_demo.py + mock_server.py + demo_mcp_server.py
├── claude/              # Claude Code 配置（非项目代码）
└── codes/               # ← 所有代码
    ├── pulse-platform/          # JS/TS 生态
    │   ├── strapi/              # Strapi 5 应用（src/api 6 个 content-type + workflow-editor 插件）
    │   └── packages/workflow-editor/  # React Flow 编辑器 npm 包 @pulse/workflow-editor
    └── pulse-engine/            # Micronaut 引擎（Kotlin/Java 21，Gradle 多模块）
        ├── core/                # 数据模型 + NodeHandler SPI + StrapiApiClient（共享）
        ├── executor/            # 分段执行器（消费 RabbitMQ，走 Strapi API）
        ├── eventbus/            # 事件总线（Webhook/lifecycle/Cron 触发，走 Strapi API）
        ├── mcp-client/          # MCP Client Manager（stdio，供 mcp-tool 节点用）
        └── mcp-server/          # MCP Server（官方 SDK + Streamable HTTP，端口 8091，走 Strapi API）
```

> ⚠️ 代码在 `codes/` 下，所有路径带 `codes/` 前缀。`StrapiApiClient` 在 `core` 模块的 `com.pulse.engine.client` 包。

---

## 二、本次 session 完整时间线（12 个 commit）

| commit | 内容 |
|---|---|
| a4a4571 | 修复 user-task 审批分支缺陷（reject 不再静默走 approve） |
| 413612f | 修复 create_workflow key 唯一性 + getWorkflow 排序 |
| 1a63ca2 | demo 套件（parallel/join/timer/wait-event/sub-workflow/ai-classify） |
| b263464 | 补全剩余 7 种节点 demo，覆盖 18/18 节点 |
| 2f34eb3 | AI 节点 schema 对齐 handler（去掉误导字段） |
| 6000388 | 接线 mcp-tool 节点（18 节点全真实现） |
| db19716 | 异常流程 demo（重试→failed） |
| 31eaa6d | P2 补偿（ForkJoin 取消逆序补偿已执行节点） |
| 294f25c | 人机协作 UI 审批（前端按钮 + server 端点 + Playwright 验证） |
| 75f2e12 | 统一走 Strapi API + status→execution_status 改名 |
| a25ca68 | 引擎/eventbus 也走 Strapi API（全部不直写数据库） |

---

## 三、当前完成度（真实状态）

| 模块 | 状态 |
|---|---|
| 引擎核心执行链 | ✅ 线性/条件/并行汇聚/user-task/timer/wait-event/sub-workflow |
| 节点 | ✅ 18 种全部真实现 |
| 触发 | ✅ Webhook / Strapi lifecycle / Cron（引擎侧）；⚠️ 种子 trigger 是死的（见踩坑） |
| AI 节点 | ✅ 接 DeepSeek（ANTHROPIC_AUTH_TOKEN） |
| 人机协作 | ✅ UI 审批打通（前端批准/拒绝/取消 + Playwright 验证） |
| 统一走 API | ✅ MCP/executor/eventbus 全走 Strapi API，不直写库 |
| 异常流程 | ✅ 重试 3 次→failed；⚠️ DLQ 消费/告警没做 |
| 补偿 | ✅ ForkJoin 取消逆序补偿；❌ Saga 补偿（6.6）没做 |
| 可靠性 | ❌ 乐观锁（S26）没做、崩溃恢复只有 mock 测试 |
| 安全 | ❌ RBAC（assignee_role）没生效、content-api 公开无鉴权 |
| 可观测性 | ❌ 无监控告警、状态还是轮询（SSE 没做） |
| 前端 | ⚠️ Design/Runs 基本可用；❌ 调试回放(S19)、设计态彻底整合 |

---

## 四、关键踩坑（本次 session 新增，务必读）

1. **Strapi 5 relation 字段 Invalid key**：`workflow_id`/`instance_id` 在 content-api 里无论什么语法（documentId/connect/数字 id/对象）都报 `Invalid key`（Strapi 已知 bug，Issue #22880）。**解法**：插件加自定义 endpoint，内部用 `strapi.documents()` 处理 relation（longhand 语法 `[{ documentId: "..." }]`）。详见 `strapi5-relation-invalid-key.md` 记忆。
2. **`strapi develop` 导致 Java HttpClient 超时**：请求根本没到达 Strapi。**必须用 `strapi start`**。
3. **`status` 是 Strapi 系统保留字段**：业务执行状态必须新字段。已改 `execution_status`（workflow-instance 和 node-execution 都要注意）。schema 字段改名需 `strapi develop` 同步 core store。
4. **mcp-client 模块无 Micronaut KSP**：`@Singleton` 不生效报 NoSuchBean，需在 executor/eventbus 用 `@Factory` 装配 bean。
5. **AI 节点 schema/handler 不一致**：4 个 AI 节点 handler 只读 `system_prompt`+`user_prompt_template`（已对齐）。
6. **strapi-entity 的 content_type 要传复数**（`event-definitions` 不是 `event-definition`）。
7. **之前 session 的坑（仍有效）**：插件 server 端必须 .js、populate:["*"] 非法、端口 8082 被占（MCP 用 8091）、Java 21。

---

## 五、运行环境

### 服务端口/账号（不变）

| 服务 | 地址 | 账号 |
|---|---|---|
| Strapi Admin | http://localhost:1337/admin | admin@example.com / <your-password> |
| RabbitMQ | :5672（管理 :15672） | pulse / pulse_dev |
| PostgreSQL | localhost:5432（docker pulse-postgres） | pulse / pulse_dev，库 pulse |
| EventBus | :8081 | — |
| MCP Server | :8091/mcp | — |
| Executor | 无 HTTP（RabbitMQ 消费者） | — |

### 启动命令（都在 codes/ 下）

**Strapi（必须 `start`，不要 `develop`）：**
```bash
cd codes/pulse-platform/strapi
nohup node node_modules/.bin/strapi start > /tmp/strapi.log 2>&1 &
```

**Executor：**
```bash
cd codes/pulse-engine
nohup ./gradlew :executor:run -Dr2dbc.datasources.default.url=r2dbc:postgresql://localhost:5432/pulse -Dr2dbc.datasources.default.username=pulse -Dr2dbc.datasources.default.password=pulse_dev -Drabbitmq.uri=amqp://pulse:pulse_dev@localhost:5672 > /tmp/executor.log 2>&1 &
```

**EventBus：**
```bash
cd codes/pulse-engine
nohup ./gradlew :eventbus:run -Dmicronaut.server.port=8081 -Dr2dbc.datasources.default.url=r2dbc:postgresql://localhost:5432/pulse -Dr2dbc.datasources.default.username=pulse -Dr2dbc.datasources.default.password=pulse_dev -Drabbitmq.uri=amqp://pulse:pulse_dev@localhost:5672 > /tmp/eventbus.log 2>&1 &
```

**MCP Server：**
```bash
cd codes/pulse-engine
nohup ./gradlew :mcp-server:run > /tmp/mcp-server.log 2>&1 &
```

> 注意：executor/eventbus 虽然已走 Strapi API，但启动命令仍带 r2dbc 参数（build.gradle 里 R2DBC 依赖还在，实际运行时只有 StrapiApiClient 用 HTTP）。未来可清理 R2DBC 依赖。

**测试 / demo：**
```bash
cd codes/pulse-engine && ./gradlew test
python3 docs/demo/engine_demo.py        # 11 场景（需 mock server: python3 docs/demo/mock_server.py &）
python3 docs/demo/pulse_demo.py         # LLM agent 动态编排（需 ANTHROPIC_AUTH_TOKEN）
```

---

## 六、关键文件位置

| 文件 | 作用 |
|---|---|
| `docs/HANDOFF.md` | 本交接文档 |
| `docs/demo/engine_demo.py` | 引擎 11 场景 demo（确定性构造） |
| `docs/demo/pulse_demo.py` | LLM agent 经 MCP 编排 demo |
| `docs/demo/mock_server.py` + `demo_mcp_server.py` | webhook / mcp-tool 场景的 mock |
| `codes/pulse-engine/core/.../client/StrapiApiClient.kt` | 共享的 Strapi API HTTP 客户端 |
| `codes/pulse-engine/executor/.../InstanceConsumer.kt` | 核心执行循环（含 resume/补偿逻辑） |
| `codes/pulse-engine/executor/.../WorkflowEngine.kt` | 节点执行 + 流转 + findNextNodes |
| `codes/pulse-engine/executor/.../handlers/*.kt` | 18 个 NodeHandler |
| `codes/pulse-engine/executor/.../InstanceRepository.kt` 等 3 个 | 走 Strapi API 的 Repository |
| `codes/pulse-engine/mcp-server/.../McpServerMain.kt` + `PulseRepository.kt` | MCP Server（10 工具，走 API） |
| `codes/pulse-platform/strapi/src/plugins/workflow-editor/server/src/controllers/instances.js` | 插件 server（自定义 endpoint：createInstance/createExecution/resume/cancel） |
| `codes/pulse-platform/strapi/src/plugins/workflow-editor/admin/src/pages/App/index.tsx` | 插件前端（Design/Runs 页 + 审批按钮） |
| `codes/pulse-platform/strapi/src/extensions/seed-node-types.ts` | 节点类型种子（AI 节点 schema 已对齐） |

---

## 七、统一走 API 的架构要点（本次重构的核心）

- 所有数据读写走 Strapi API，**不再有 JDBC/R2DBC 直写数据库**。
- `StrapiApiClient`（core 模块）封装 HTTP 调 content-api，MCP/executor/eventbus 共用。
- **relation 字段**（workflow-instance.workflow_id、node-execution.instance_id）走自定义 endpoint（插件 `instances.js`），内部用 `strapi.documents()` 处理（绕开 content-api 的 relation bug）。
- **context 的 merge / error_log 的 append** 走 API 时是「GET 现有 → merge → PUT 整体」（`InstanceRepository` 里已实现）。
- 代价：引擎每个节点执行多次 HTTP 往返（性能未压测，见路线图阶段 2）。

---

## 八、下一步（商用路线图，已和用户对齐）

### 阶段 0：产品假设验证（Gate，最高优先级）
拿 demo 找 **5~10 个真实 Strapi 用户**访谈，验证「内容团队真的需要原生工作流引擎」。**假设不成立就止损，不继续投入。**

### 阶段 1：MVP 硬化（不丢数据、不崩）
- 乐观锁（S26）、崩溃恢复真验证、DLQ 消费+告警
- RBAC（assignee_role 生效）、content-api 鉴权
- 前端设计态彻底整合、调试回放（S19）

### 阶段 2：Beta（稳定 + 可观测 + 性能）
- Saga 补偿（6.6）、SSE 流式推送、监控告警
- 性能压测 + 优化（走 API 后高频 HTTP）、真集成测试 + CI/CD

### 阶段 3：GA（商用）
- 多租户/计费/配额、安全审计、文档、种子 trigger 修复

---

## 九、跨 session 记忆（自动加载，见 MEMORY.md）

- pulse-demo-phase（阶段定位：造 demo/产品验证优先）
- strapi5-relation-invalid-key（relation 字段 bug + develop 超时 + status 保留字段）
- ai-node-schema-handler-mismatch
- strapi-entity-plural-content-type
- mcp-client-module-no-ksp
- strapi5-local-plugin-gotchas、rabbitmq-delayed-exchange-plugin、pulse-seed-triggers-dead、verify-before-asking-user

---

> 当前运行状态：Strapi(start) / executor / eventbus / MCP 都在跑，全部走 Strapi API，工作区干净（HEAD = a25ca68）。
