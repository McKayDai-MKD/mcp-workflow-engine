# Pulse Plan 3: 前端编辑器 + MCP 集成

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.

**Goal:** 构建基于 React Flow 的三态合一工作流编辑器，封装为 Strapi Plugin 和独立 npm 包，同时实现 MCP Client Manager 和内置 MCP Server。

**Architecture:** React + TypeScript 编辑器核心 → 同时输出 npm 包 + Strapi Plugin。MCP 层在 Micronaut 引擎中实现 Client Manager（连接外部 MCP Server）和内置 Server（暴露工作流 API 给外部 AI）。

**Tech Stack:** React 18, TypeScript, React Flow, @strapi/design-system, Vite, MCP SDK (Java/Kotlin)

---

## Tasks

### Task 1: 编辑器项目脚手架

**Files:**
- Create: `pulse-platform/packages/workflow-editor/package.json`
- Create: `pulse-platform/packages/workflow-editor/tsconfig.json`
- Create: `pulse-platform/packages/workflow-editor/vite.config.ts`
- Create: `pulse-platform/packages/workflow-editor/src/index.ts`

用 Vite + React 18 + TypeScript 搭建编辑器核心包。入口导出 `<WorkflowEditor>` 组件，接受 props: `apiBaseUrl`, `authToken`, `workflowId`, `mode` (design/view/instance)。

### Task 2: React Flow 画布核心

- Create `src/components/Canvas.tsx` — React Flow 画布封装，处理节点拖拽、连线、缩放
- Create `src/components/nodes/` — 自定义节点渲染组件（每种 nodeType 一个 React 组件）
- Create `src/components/edges/` — 自定义边组件（条件表达式显示）
- Create `src/components/NodePanel.tsx` — 左侧节点拖拽面板
- Create `src/components/PropertiesPanel.tsx` — 右侧属性编辑面板

### Task 3: 三态合一

- 设计态：`mode="design"` — 拖拽编辑，保存到 Strapi API
- 运行态：`mode="view"` — 实时高亮当前节点，展示实例执行状态（轮询 Strapi API）
- 调试态：`mode="instance"` — 展示历史执行轨迹，回放动画

### Task 4: 数据适配层

- `src/adapters/strapiAdapter.ts` — Strapi API 数据格式 ↔ React Flow 格式
- `src/hooks/useWorkflow.ts` — 加载/保存工作流定义
- `src/hooks/useInstance.ts` — 加载/轮询实例状态

### Task 5: Strapi Plugin 封装

- 在 `strapi/src/plugins/workflow-editor/` 创建 Strapi 5 插件
- 注册管理面板路由 `/workflow-designer`
- 使用 `@strapi/design-system` UI 组件
- 引用 `@pulse/workflow-editor` npm 包的 `<WorkflowEditor>` 组件

### Task 6: Web Component 构建

- 在 Vite 配置中添加 Web Component 构建入口
- 输出 `<pulse-workflow-editor>` 自定义元素
- 属性接口：api-base-url, auth-token, workflow-id, mode
- 事件接口：workflow-saved, workflow-published

### Task 7: MCP Client Manager (pulse-engine)

在 pulse-engine 中新增 `mcp-client/` 模块：
- `MCPClientManager.kt` — 管理多个 MCP Server 连接池（stdio 子进程 + HTTP-SSE）
- `MCPConnection.kt` — 单个连接的生命周期管理
- `ToolRegistry.kt` — 工具/资源发现与缓存

### Task 8: MCP Server 内置 (pulse-engine)

在 pulse-engine 中新增 `mcp-server/` 模块：
- `WorkflowMCPServer.kt` — SSE 端点 `/mcp/sse`
- 暴露 Tools: `list_workflows`, `get_workflow`, `trigger_workflow`, `get_instance`, `cancel_instance`, `list_instances`
- 暴露 Resources: `workflow://list`, `workflow://{id}/definition`, `workflow://instances/{id}`

### Task 9: 集成验证

- Strapi Plugin 在 Strapi 5 管理面板中可用
- 编辑器可加载/保存工作流
- MCP Server SSE 端点可连接
