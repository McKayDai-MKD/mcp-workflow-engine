# Pulse Plan 1: 基础设施 + Strapi 数据层

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 搭建 Docker 基础设施（PostgreSQL + RabbitMQ），初始化 Strapi 5 项目，创建 6 个 Content-Type 及其 REST API，配置 RBAC 和生命周期钩子。

**Architecture:** Docker Compose 编排三个服务（strapi, postgres, rabbitmq）。Strapi 通过 Bookshelf/knex 连接 PostgreSQL。所有 Content-Type 暴露 REST API，生命周期钩子向 RabbitMQ 发送事件。

**Tech Stack:** Docker Compose, Strapi 5, PostgreSQL 16, RabbitMQ 4 (Alpine), Node.js 20+

---

## File Structure (Plan 1)

```
pulse-platform/
├── docker-compose.yml                    # PG + RabbitMQ + Strapi
├── strapi/                               # Strapi 5 项目（create-strapi-app 生成）
│   ├── config/
│   │   ├── database.ts                   # PG 连接配置
│   │   ├── server.ts                     # 端口、主机配置
│   │   └── admin.ts                      # 管理面板配置
│   ├── src/
│   │   ├── admin/
│   │   │   └── app.ts                    # 管理面板入口
│   │   ├── api/
│   │   │   ├── workflow/
│   │   │   │   ├── content-types/workflow/schema.json
│   │   │   │   ├── controllers/workflow.ts
│   │   │   │   ├── routes/workflow.ts
│   │   │   │   └── services/workflow.ts
│   │   │   ├── workflow-instance/
│   │   │   │   ├── content-types/workflow-instance/schema.json
│   │   │   │   ├── controllers/workflow-instance.ts
│   │   │   │   ├── routes/workflow-instance.ts
│   │   │   │   └── services/workflow-instance.ts
│   │   │   ├── node-execution/
│   │   │   │   ├── content-types/node-execution/schema.json
│   │   │   │   ├── controllers/node-execution.ts
│   │   │   │   ├── routes/node-execution.ts
│   │   │   │   └── services/node-execution.ts
│   │   │   ├── mcp-server-registry/
│   │   │   │   ├── content-types/mcp-server-registry/schema.json
│   │   │   │   ├── controllers/mcp-server-registry.ts
│   │   │   │   ├── routes/mcp-server-registry.ts
│   │   │   │   └── services/mcp-server-registry.ts
│   │   │   ├── node-type/
│   │   │   │   ├── content-types/node-type/schema.json
│   │   │   │   ├── controllers/node-type.ts
│   │   │   │   ├── routes/node-type.ts
│   │   │   │   └── services/node-type.ts
│   │   │   └── event-definition/
│   │   │       ├── content-types/event-definition/schema.json
│   │   │       ├── controllers/event-definition.ts
│   │   │       ├── routes/event-definition.ts
│   │   │       └── services/event-definition.ts
│   │   └── extensions/
│   │       └── lifecycle-hooks.ts         # 全局生命周期钩子注册
│   └── package.json
└── packages/                              # (Plan 3 填充)
```

---

### Task 1: Docker Compose 基础设施

**Files:**
- Create: `pulse-platform/docker-compose.yml`

- [ ] **Step 1: 创建 docker-compose.yml**

```yaml
version: "3.9"

services:
  postgres:
    image: postgres:16-alpine
    container_name: pulse-postgres
    environment:
      POSTGRES_USER: pulse
      POSTGRES_PASSWORD: pulse_dev
      POSTGRES_DB: pulse
    ports:
      - "5432:5432"
    volumes:
      - pgdata:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U pulse -d pulse"]
      interval: 5s
      timeout: 3s
      retries: 5

  rabbitmq:
    image: rabbitmq:4-management-alpine
    container_name: pulse-rabbitmq
    environment:
      RABBITMQ_DEFAULT_USER: pulse
      RABBITMQ_DEFAULT_PASS: pulse_dev
    ports:
      - "5672:5672"
      - "15672:15672"
    volumes:
      - rabbitdata:/var/lib/rabbitmq
    healthcheck:
      test: ["CMD", "rabbitmqctl", "status"]
      interval: 5s
      timeout: 3s
      retries: 5

  strapi:
    build:
      context: ./strapi
      dockerfile: Dockerfile
    container_name: pulse-strapi
    environment:
      DATABASE_HOST: postgres
      DATABASE_PORT: 5432
      DATABASE_NAME: pulse
      DATABASE_USERNAME: pulse
      DATABASE_PASSWORD: pulse_dev
      RABBITMQ_HOST: rabbitmq
      RABBITMQ_PORT: 5672
      RABBITMQ_USER: pulse
      RABBITMQ_PASSWORD: pulse_dev
    ports:
      - "1337:1337"
    depends_on:
      postgres:
        condition: service_healthy
      rabbitmq:
        condition: service_healthy
    volumes:
      - ./strapi/src:/opt/app/src
      - ./strapi/config:/opt/app/config

volumes:
  pgdata:
  rabbitdata:
```

- [ ] **Step 2: 验证 Docker Compose 语法**

Run: `cd pulse-platform && docker compose config`
Expected: 输出完整的合并配置，无错误

- [ ] **Step 3: 启动基础设施服务**

Run: `cd pulse-platform && docker compose up -d postgres rabbitmq`
Expected: 两个容器启动成功

- [ ] **Step 4: 验证 PostgreSQL**

Run: `docker exec pulse-postgres pg_isready -U pulse -d pulse`
Expected: `stdin: accepting connections`

- [ ] **Step 5: 验证 RabbitMQ**

Run: `curl -u pulse:pulse_dev http://localhost:15672/api/overview`
Expected: JSON 响应，包含 RabbitMQ 管理统计

- [ ] **Step 6: Commit**

```bash
git add pulse-platform/docker-compose.yml
git commit -m "feat: add Docker Compose with PostgreSQL and RabbitMQ"
```

---

### Task 2: 初始化 Strapi 5 项目

**Files:**
- Create: `pulse-platform/strapi/` (通过 create-strapi-app 生成整个项目)

- [ ] **Step 1: 使用官方 CLI 创建 Strapi 5 项目**

Run:
```bash
cd pulse-platform
npx create-strapi-app@latest strapi \
  --quickstart \
  --no-run \
  --skip-cloud
```

Expected: 项目在 `pulse-platform/strapi/` 创建成功

- [ ] **Step 2: 安装 RabbitMQ 客户端依赖**

Run: `cd pulse-platform/strapi && npm install amqplib`
Expected: `amqplib` 添加到 `package.json`

- [ ] **Step 3: 创建 Strapi Dockerfile**

File: `pulse-platform/strapi/Dockerfile`
```dockerfile
FROM node:20-alpine

WORKDIR /opt/app

COPY package.json package-lock.json ./
RUN npm ci --only=production

COPY . .

RUN npm run build

EXPOSE 1337

CMD ["npm", "run", "start"]
```

- [ ] **Step 4: Commit**

```bash
git add pulse-platform/strapi/
git commit -m "feat: initialize Strapi 5 project with amqplib"
```

---

### Task 3: 配置 Strapi 数据层 — Workflow Content-Type

**Files:**
- Create: `pulse-platform/strapi/src/api/workflow/content-types/workflow/schema.json`
- Create: `pulse-platform/strapi/src/api/workflow/controllers/workflow.ts`
- Create: `pulse-platform/strapi/src/api/workflow/routes/workflow.ts`
- Create: `pulse-platform/strapi/src/api/workflow/services/workflow.ts`

- [ ] **Step 1: 创建 Workflow Schema**

File: `pulse-platform/strapi/src/api/workflow/content-types/workflow/schema.json`
```json
{
  "kind": "collectionType",
  "collectionName": "workflows",
  "info": {
    "singularName": "workflow",
    "pluralName": "workflows",
    "displayName": "Workflow",
    "description": "工作流定义"
  },
  "options": {
    "draftAndPublish": true,
    "comment": "published_at 判断是否可触发；version 用于实例绑定版本"
  },
  "attributes": {
    "name": {
      "type": "string",
      "required": true,
      "maxLength": 255
    },
    "key": {
      "type": "uid",
      "targetField": "name",
      "required": true
    },
    "description": {
      "type": "text"
    },
    "category": {
      "type": "enumeration",
      "enum": ["content", "notification", "integration", "custom"],
      "default": "content"
    },
    "enabled": {
      "type": "boolean",
      "default": false
    },
    "version": {
      "type": "integer",
      "default": 1,
      "min": 1
    },
    "nodes": {
      "type": "json",
      "required": true
    },
    "edges": {
      "type": "json",
      "required": true
    },
    "trigger_config": {
      "type": "json"
    }
  }
}
```

- [ ] **Step 2: 创建 Workflow Controller**

File: `pulse-platform/strapi/src/api/workflow/controllers/workflow.ts`
```typescript
import { factories } from "@strapi/strapi";

export default factories.createCoreController("api::workflow.workflow", ({ strapi }) => ({
  async find(ctx) {
    const { data, meta } = await super.find(ctx);
    return { data, meta };
  },

  async findOne(ctx) {
    const { id } = ctx.params;
    const entity = await strapi.documents("api::workflow.workflow").findOne({
      documentId: id,
      populate: ["*"],
    });
    return { data: entity };
  },

  async create(ctx) {
    const result = await super.create(ctx);
    return result;
  },

  async update(ctx) {
    const { id } = ctx.params;
    const existing = await strapi.documents("api::workflow.workflow").findOne({
      documentId: id,
    });

    if (existing && existing.publishedAt) {
      const newVersion = (existing.version || 1) + 1;
      ctx.request.body.data = {
        ...ctx.request.body.data,
        version: newVersion,
      };
    }

    const result = await super.update(ctx);
    return result;
  },
}));
```

- [ ] **Step 3: 创建 Workflow Routes**

File: `pulse-platform/strapi/src/api/workflow/routes/workflow.ts`
```typescript
export default {
  routes: [
    {
      method: "GET",
      path: "/workflows",
      handler: "workflow.find",
      config: {
        policies: [],
        auth: false,
      },
    },
    {
      method: "GET",
      path: "/workflows/:id",
      handler: "workflow.findOne",
      config: {
        policies: [],
        auth: false,
      },
    },
    {
      method: "POST",
      path: "/workflows",
      handler: "workflow.create",
      config: {
        policies: [],
        auth: false,
      },
    },
    {
      method: "PUT",
      path: "/workflows/:id",
      handler: "workflow.update",
      config: {
        policies: [],
        auth: false,
      },
    },
    {
      method: "DELETE",
      path: "/workflows/:id",
      handler: "workflow.delete",
      config: {
        policies: [],
        auth: false,
      },
    },
  ],
};
```

> **Note:** 权限策略（`policies: [], auth: false`）在开发阶段开放，Task 7 配置 RBAC 后收紧。

- [ ] **Step 4: 创建 Workflow Service**

File: `pulse-platform/strapi/src/api/workflow/services/workflow.ts`
```typescript
import { factories } from "@strapi/strapi";

export default factories.createCoreService("api::workflow.workflow", ({ strapi }) => ({
  async findPublishedByEvent(eventType: string, contentType?: string) {
    const filters: Record<string, any> = {
      publishedAt: { $notNull: true },
      enabled: true,
    };

    if (contentType) {
      filters["trigger_config.content_type"] = contentType;
    }

    if (eventType) {
      filters["trigger_config.event"] = eventType;
    }

    const workflows = await strapi.documents("api::workflow.workflow").findMany({
      filters,
      populate: ["*"],
    });

    return workflows;
  },

  async createNewVersion(documentId: string) {
    const existing = await strapi.documents("api::workflow.workflow").findOne({
      documentId,
    });

    if (!existing) return null;

    return strapi.documents("api::workflow.workflow").update({
      documentId,
      data: {
        version: (existing.version || 1) + 1,
      },
    });
  },
}));
```

- [ ] **Step 5: 启动 Strapi 并验证 API**

Run: `cd pulse-platform/strapi && npm run develop`
然后在新终端：
```bash
curl -X POST http://localhost:1337/api/workflows \
  -H "Content-Type: application/json" \
  -d '{
    "data": {
      "name": "Test Workflow",
      "key": "test-workflow",
      "nodes": [{"id":"start","type":"start","label":"Start","position":{"x":100,"y":100},"config":{}}],
      "edges": [],
      "trigger_config": {"type":"webhook","event":"test.event"}
    }
  }'
```
Expected: 返回创建的 Workflow 对象，HTTP 201

Run: `curl http://localhost:1337/api/workflows`
Expected: 返回包含刚才创建的 Workflow 的列表

- [ ] **Step 6: Commit**

```bash
git add pulse-platform/strapi/src/api/workflow/
git commit -m "feat: add Workflow Content-Type with CRUD API"
```

---

### Task 4: WorkflowInstance Content-Type

**Files:**
- Create: `pulse-platform/strapi/src/api/workflow-instance/content-types/workflow-instance/schema.json`
- Create: `pulse-platform/strapi/src/api/workflow-instance/controllers/workflow-instance.ts`
- Create: `pulse-platform/strapi/src/api/workflow-instance/routes/workflow-instance.ts`
- Create: `pulse-platform/strapi/src/api/workflow-instance/services/workflow-instance.ts`

- [ ] **Step 1: 创建 WorkflowInstance Schema**

File: `pulse-platform/strapi/src/api/workflow-instance/content-types/workflow-instance/schema.json`
```json
{
  "kind": "collectionType",
  "collectionName": "workflow_instances",
  "info": {
    "singularName": "workflow-instance",
    "pluralName": "workflow-instances",
    "displayName": "WorkflowInstance",
    "description": "工作流实例——每次触发创建一条"
  },
  "options": {
    "draftAndPublish": false
  },
  "attributes": {
    "workflow_id": {
      "type": "relation",
      "relation": "manyToOne",
      "target": "api::workflow.workflow"
    },
    "workflow_version": {
      "type": "integer",
      "required": true,
      "default": 1
    },
    "status": {
      "type": "enumeration",
      "enum": ["created", "running", "suspended", "completed", "failed", "cancelled"],
      "default": "created",
      "required": true
    },
    "current_node_ids": {
      "type": "json",
      "default": []
    },
    "context": {
      "type": "json",
      "default": {}
    },
    "owner_id": {
      "type": "string",
      "maxLength": 255
    },
    "started_at": {
      "type": "datetime"
    },
    "completed_at": {
      "type": "datetime"
    },
    "last_heartbeat": {
      "type": "datetime"
    },
    "retry_count": {
      "type": "integer",
      "default": 0,
      "min": 0
    },
    "lock_version": {
      "type": "integer",
      "default": 0,
      "min": 0
    },
    "error_log": {
      "type": "json",
      "default": []
    }
  }
}
```

- [ ] **Step 2: 创建 WorkflowInstance Controller**

File: `pulse-platform/strapi/src/api/workflow-instance/controllers/workflow-instance.ts`
```typescript
import { factories } from "@strapi/strapi";

export default factories.createCoreController("api::workflow-instance.workflow-instance", ({ strapi }) => ({
  async find(ctx) {
    const { data, meta } = await super.find(ctx);
    return { data, meta };
  },

  async findOne(ctx) {
    const { id } = ctx.params;
    const entity = await strapi.documents("api::workflow-instance.workflow-instance").findOne({
      documentId: id,
      populate: ["workflow_id"],
    });
    return { data: entity };
  },

  async create(ctx) {
    const result = await super.create(ctx);
    return result;
  },

  async update(ctx) {
    const { id } = ctx.params;
    const { lock_version } = ctx.request.body.data;

    const existing = await strapi.documents("api::workflow-instance.workflow-instance").findOne({
      documentId: id,
    });

    if (existing && lock_version !== undefined && existing.lock_version !== lock_version) {
      return ctx.conflict("实例已被其他进程更新，请重试", {
        current_version: existing.lock_version,
      });
    }

    if (existing) {
      ctx.request.body.data.lock_version = existing.lock_version + 1;
    }

    return super.update(ctx);
  },
}));
```

- [ ] **Step 3: 创建 WorkflowInstance Routes**

File: `pulse-platform/strapi/src/api/workflow-instance/routes/workflow-instance.ts`
```typescript
export default {
  routes: [
    {
      method: "GET",
      path: "/workflow-instances",
      handler: "workflow-instance.find",
      config: { policies: [], auth: false },
    },
    {
      method: "GET",
      path: "/workflow-instances/:id",
      handler: "workflow-instance.findOne",
      config: { policies: [], auth: false },
    },
    {
      method: "POST",
      path: "/workflow-instances",
      handler: "workflow-instance.create",
      config: { policies: [], auth: false },
    },
    {
      method: "PUT",
      path: "/workflow-instances/:id",
      handler: "workflow-instance.update",
      config: { policies: [], auth: false },
    },
    {
      method: "DELETE",
      path: "/workflow-instances/:id",
      handler: "workflow-instance.delete",
      config: { policies: [], auth: false },
    },
  ],
};
```

- [ ] **Step 4: 创建 WorkflowInstance Service**

File: `pulse-platform/strapi/src/api/workflow-instance/services/workflow-instance.ts`
```typescript
import { factories } from "@strapi/strapi";

export default factories.createCoreService("api::workflow-instance.workflow-instance", ({ strapi }) => ({
  async findByStatus(status: string | string[], limit = 100) {
    const statuses = Array.isArray(status) ? status : [status];
    return strapi.documents("api::workflow-instance.workflow-instance").findMany({
      filters: { status: { $in: statuses } },
      limit,
      populate: ["workflow_id"],
    });
  },

  async findByOwner(ownerId: string, limit = 100) {
    return strapi.documents("api::workflow-instance.workflow-instance").findMany({
      filters: { owner_id: ownerId },
      limit,
      populate: ["workflow_id"],
    });
  },

  async updateHeartbeat(documentId: string) {
    return strapi.documents("api::workflow-instance.workflow-instance").update({
      documentId,
      data: { last_heartbeat: new Date().toISOString() },
    });
  },

  async updateStatus(documentId: string, status: string, extra: Record<string, any> = {}) {
    const data: Record<string, any> = { status, ...extra };
    if (status === "running" && !extra.started_at) {
      data.started_at = new Date().toISOString();
    }
    if (["completed", "failed", "cancelled"].includes(status)) {
      data.completed_at = new Date().toISOString();
    }
    return strapi.documents("api::workflow-instance.workflow-instance").update({
      documentId,
      data,
    });
  },

  async appendError(documentId: string, error: Record<string, any>) {
    const instance = await strapi.documents("api::workflow-instance.workflow-instance").findOne({
      documentId,
    });
    const errorLog = [...(instance.error_log || []), { ...error, timestamp: new Date().toISOString() }];
    return strapi.documents("api::workflow-instance.workflow-instance").update({
      documentId,
      data: { error_log: errorLog },
    });
  },
}));
```

- [ ] **Step 5: 验证 WorkflowInstance API**

Run:
```bash
# 先获取 workflow ID
WORKFLOW_ID=$(curl -s http://localhost:1337/api/workflows | python3 -c "import sys,json; print(json.load(sys.stdin)['data'][0]['documentId'])")

# 创建实例
curl -X POST http://localhost:1337/api/workflow-instances \
  -H "Content-Type: application/json" \
  -d "{
    \"data\": {
      \"workflow_id\": \"$WORKFLOW_ID\",
      \"workflow_version\": 1,
      \"status\": \"created\",
      \"current_node_ids\": [\"start\"],
      \"context\": {\"test\": true},
      \"owner_id\": \"user-1\"
    }
  }"
```
Expected: HTTP 201，返回创建的实例

- [ ] **Step 6: 验证乐观锁**

Run:
```bash
INSTANCE_ID=$(curl -s http://localhost:1337/api/workflow-instances | python3 -c "import sys,json; print(json.load(sys.stdin)['data'][0]['documentId'])")

# 第一次更新（lock_version=0）
curl -X PUT "http://localhost:1337/api/workflow-instances/$INSTANCE_ID" \
  -H "Content-Type: application/json" \
  -d '{"data":{"status":"running","lock_version":0}}'

# 第二次用旧 lock_version=0 再更新，应该返回 409
curl -X PUT "http://localhost:1337/api/workflow-instances/$INSTANCE_ID" \
  -H "Content-Type: application/json" \
  -d '{"data":{"status":"completed","lock_version":0}}'
```
Expected: 第二次请求返回 409 Conflict

- [ ] **Step 7: Commit**

```bash
git add pulse-platform/strapi/src/api/workflow-instance/
git commit -m "feat: add WorkflowInstance Content-Type with optimistic locking"
```

---

### Task 5: NodeExecution Content-Type

**Files:**
- Create: `pulse-platform/strapi/src/api/node-execution/content-types/node-execution/schema.json`
- Create: `pulse-platform/strapi/src/api/node-execution/controllers/node-execution.ts`
- Create: `pulse-platform/strapi/src/api/node-execution/routes/node-execution.ts`
- Create: `pulse-platform/strapi/src/api/node-execution/services/node-execution.ts`

- [ ] **Step 1: 创建 NodeExecution Schema**

File: `pulse-platform/strapi/src/api/node-execution/content-types/node-execution/schema.json`
```json
{
  "kind": "collectionType",
  "collectionName": "node_executions",
  "info": {
    "singularName": "node-execution",
    "pluralName": "node-executions",
    "displayName": "NodeExecution",
    "description": "节点执行记录——每次节点执行产生一条，用于幂等检查和审计"
  },
  "options": {
    "draftAndPublish": false
  },
  "attributes": {
    "instance_id": {
      "type": "relation",
      "relation": "manyToOne",
      "target": "api::workflow-instance.workflow-instance"
    },
    "node_id": {
      "type": "string",
      "required": true,
      "maxLength": 100
    },
    "node_type": {
      "type": "string",
      "required": true,
      "maxLength": 100
    },
    "status": {
      "type": "enumeration",
      "enum": ["pending", "running", "completed", "failed"],
      "default": "pending",
      "required": true
    },
    "input": {
      "type": "json"
    },
    "output": {
      "type": "json"
    },
    "error_message": {
      "type": "text"
    },
    "started_at": {
      "type": "datetime"
    },
    "completed_at": {
      "type": "datetime"
    }
  }
}
```

- [ ] **Step 2: 创建 NodeExecution Controller**

File: `pulse-platform/strapi/src/api/node-execution/controllers/node-execution.ts`
```typescript
import { factories } from "@strapi/strapi";

export default factories.createCoreController("api::node-execution.node-execution");
```

- [ ] **Step 3: 创建 NodeExecution Routes**

File: `pulse-platform/strapi/src/api/node-execution/routes/node-execution.ts`
```typescript
export default {
  routes: [
    { method: "GET", path: "/node-executions", handler: "node-execution.find", config: { policies: [], auth: false } },
    { method: "GET", path: "/node-executions/:id", handler: "node-execution.findOne", config: { policies: [], auth: false } },
    { method: "POST", path: "/node-executions", handler: "node-execution.create", config: { policies: [], auth: false } },
    { method: "PUT", path: "/node-executions/:id", handler: "node-execution.update", config: { policies: [], auth: false } },
    { method: "DELETE", path: "/node-executions/:id", handler: "node-execution.delete", config: { policies: [], auth: false } },
  ],
};
```

- [ ] **Step 4: 创建 NodeExecution Service**

File: `pulse-platform/strapi/src/api/node-execution/services/node-execution.ts`
```typescript
import { factories } from "@strapi/strapi";

export default factories.createCoreService("api::node-execution.node-execution", ({ strapi }) => ({
  async findByInstanceAndNode(instanceDocumentId: string, nodeId: string) {
    const instances = await strapi.documents("api::workflow-instance.workflow-instance").findMany({
      filters: { documentId: instanceDocumentId },
    });
    if (!instances.length) return null;

    const executions = await strapi.documents("api::node-execution.node-execution").findMany({
      filters: {
        instance_id: instances[0].id,
        node_id: nodeId,
        status: "completed",
      },
      limit: 1,
    });
    return executions.length > 0 ? executions[0] : null;
  },

  async findByInstance(instanceDocumentId: string) {
    const instances = await strapi.documents("api::workflow-instance.workflow-instance").findMany({
      filters: { documentId: instanceDocumentId },
    });
    if (!instances.length) return [];

    return strapi.documents("api::node-execution.node-execution").findMany({
      filters: { instance_id: instances[0].id },
      sort: "createdAt:asc",
      limit: 500,
    });
  },

  async recordExecution(
    instanceDocumentId: string,
    nodeId: string,
    nodeType: string,
    input: Record<string, any>,
    output: Record<string, any> | null,
    errorMessage: string | null
  ) {
    const instances = await strapi.documents("api::workflow-instance.workflow-instance").findMany({
      filters: { documentId: instanceDocumentId },
    });
    if (!instances.length) return null;

    const now = new Date().toISOString();
    const status = errorMessage ? "failed" : "completed";

    return strapi.documents("api::node-execution.node-execution").create({
      data: {
        instance_id: instances[0].id,
        node_id: nodeId,
        node_type: nodeType,
        status,
        input,
        output,
        error_message: errorMessage,
        started_at: now,
        completed_at: now,
      },
    });
  },
}));
```

- [ ] **Step 5: 验证 NodeExecution API**

Run:
```bash
INSTANCE_ID=$(curl -s http://localhost:1337/api/workflow-instances | python3 -c "import sys,json; print(json.load(sys.stdin)['data'][0]['documentId'])")

curl -X POST http://localhost:1337/api/node-executions \
  -H "Content-Type: application/json" \
  -d "{
    \"data\": {
      \"instance_id\": \"$INSTANCE_ID\",
      \"node_id\": \"start\",
      \"node_type\": \"start\",
      \"status\": \"completed\",
      \"input\": {\"context\": {}},
      \"output\": {\"next\": \"default\"}
    }
  }"
```
Expected: HTTP 201，返回创建的执行记录

- [ ] **Step 6: Commit**

```bash
git add pulse-platform/strapi/src/api/node-execution/
git commit -m "feat: add NodeExecution Content-Type for idempotency and audit"
```

---

### Task 6: MCPServerRegistry, NodeType, EventDefinition Content-Types

**Files:**
- Create: `pulse-platform/strapi/src/api/mcp-server-registry/content-types/mcp-server-registry/schema.json`
- Create: `pulse-platform/strapi/src/api/mcp-server-registry/controllers/mcp-server-registry.ts`
- Create: `pulse-platform/strapi/src/api/mcp-server-registry/routes/mcp-server-registry.ts`
- Create: `pulse-platform/strapi/src/api/mcp-server-registry/services/mcp-server-registry.ts`
- Create: `pulse-platform/strapi/src/api/node-type/content-types/node-type/schema.json`
- Create: `pulse-platform/strapi/src/api/node-type/controllers/node-type.ts`
- Create: `pulse-platform/strapi/src/api/node-type/routes/node-type.ts`
- Create: `pulse-platform/strapi/src/api/node-type/services/node-type.ts`
- Create: `pulse-platform/strapi/src/api/event-definition/content-types/event-definition/schema.json`
- Create: `pulse-platform/strapi/src/api/event-definition/controllers/event-definition.ts`
- Create: `pulse-platform/strapi/src/api/event-definition/routes/event-definition.ts`
- Create: `pulse-platform/strapi/src/api/event-definition/services/event-definition.ts`

- [ ] **Step 1: MCPServerRegistry Schema**

File: `pulse-platform/strapi/src/api/mcp-server-registry/content-types/mcp-server-registry/schema.json`
```json
{
  "kind": "collectionType",
  "collectionName": "mcp_server_registry",
  "info": {
    "singularName": "mcp-server-registry",
    "pluralName": "mcp-server-registries",
    "displayName": "MCPServerRegistry",
    "description": "MCP Server 连接配置注册表"
  },
  "options": { "draftAndPublish": false },
  "attributes": {
    "name": { "type": "string", "required": true, "unique": true, "maxLength": 100 },
    "description": { "type": "text" },
    "transport": { "type": "enumeration", "enum": ["stdio", "http-sse"], "default": "http-sse", "required": true },
    "command": { "type": "string", "maxLength": 500, "private": true },
    "args": { "type": "json", "default": [] },
    "env": { "type": "json", "default": {} },
    "url": { "type": "string", "maxLength": 500 },
    "headers": { "type": "json", "default": {} },
    "timeout_ms": { "type": "integer", "default": 30000, "min": 1000 },
    "allowed_tools": { "type": "json", "default": [] },
    "enabled": { "type": "boolean", "default": false }
  }
}
```

- [ ] **Step 2: MCPServerRegistry Controller/Routes/Service**

File: `pulse-platform/strapi/src/api/mcp-server-registry/controllers/mcp-server-registry.ts`
```typescript
import { factories } from "@strapi/strapi";

export default factories.createCoreController("api::mcp-server-registry.mcp-server-registry", ({ strapi }) => ({
  async find(ctx) {
    const { data, meta } = await super.find(ctx);
    return { data, meta };
  },
}));
```

File: `pulse-platform/strapi/src/api/mcp-server-registry/routes/mcp-server-registry.ts`
```typescript
export default {
  routes: [
    { method: "GET", path: "/mcp-server-registries", handler: "mcp-server-registry.find", config: { policies: [], auth: false } },
    { method: "GET", path: "/mcp-server-registries/:id", handler: "mcp-server-registry.findOne", config: { policies: [], auth: false } },
    { method: "POST", path: "/mcp-server-registries", handler: "mcp-server-registry.create", config: { policies: [], auth: false } },
    { method: "PUT", path: "/mcp-server-registries/:id", handler: "mcp-server-registry.update", config: { policies: [], auth: false } },
    { method: "DELETE", path: "/mcp-server-registries/:id", handler: "mcp-server-registry.delete", config: { policies: [], auth: false } },
  ],
};
```

File: `pulse-platform/strapi/src/api/mcp-server-registry/services/mcp-server-registry.ts`
```typescript
import { factories } from "@strapi/strapi";

export default factories.createCoreService("api::mcp-server-registry.mcp-server-registry", ({ strapi }) => ({
  async findEnabled() {
    return strapi.documents("api::mcp-server-registry.mcp-server-registry").findMany({
      filters: { enabled: true },
    });
  },

  async findByName(name: string) {
    const results = await strapi.documents("api::mcp-server-registry.mcp-server-registry").findMany({
      filters: { name, enabled: true },
      limit: 1,
    });
    return results.length > 0 ? results[0] : null;
  },
}));
```

- [ ] **Step 3: NodeType Schema**

File: `pulse-platform/strapi/src/api/node-type/content-types/node-type/schema.json`
```json
{
  "kind": "collectionType",
  "collectionName": "node_types",
  "info": {
    "singularName": "node-type",
    "pluralName": "node-types",
    "displayName": "NodeType",
    "description": "可用节点类型定义及其配置 Schema"
  },
  "options": { "draftAndPublish": false },
  "attributes": {
    "type": { "type": "string", "required": true, "unique": true, "maxLength": 100 },
    "label": { "type": "string", "required": true, "maxLength": 100 },
    "category": {
      "type": "enumeration",
      "enum": ["flow", "content", "ai", "human", "integration", "schedule"],
      "default": "flow",
      "required": true
    },
    "icon": { "type": "string", "maxLength": 50, "default": "circle" },
    "description": { "type": "text" },
    "config_schema": { "type": "json", "required": true },
    "enabled": { "type": "boolean", "default": true }
  }
}
```

- [ ] **Step 4: NodeType Controller/Routes/Service**

File: `pulse-platform/strapi/src/api/node-type/controllers/node-type.ts`
```typescript
import { factories } from "@strapi/strapi";

export default factories.createCoreController("api::node-type.node-type");
```

File: `pulse-platform/strapi/src/api/node-type/routes/node-type.ts`
```typescript
export default {
  routes: [
    { method: "GET", path: "/node-types", handler: "node-type.find", config: { policies: [], auth: false } },
    { method: "GET", path: "/node-types/:id", handler: "node-type.findOne", config: { policies: [], auth: false } },
    { method: "POST", path: "/node-types", handler: "node-type.create", config: { policies: [], auth: false } },
    { method: "PUT", path: "/node-types/:id", handler: "node-type.update", config: { policies: [], auth: false } },
    { method: "DELETE", path: "/node-types/:id", handler: "node-type.delete", config: { policies: [], auth: false } },
  ],
};
```

File: `pulse-platform/strapi/src/api/node-type/services/node-type.ts`
```typescript
import { factories } from "@strapi/strapi";

export default factories.createCoreService("api::node-type.node-type", ({ strapi }) => ({
  async findByCategory(category: string) {
    return strapi.documents("api::node-type.node-type").findMany({
      filters: { category, enabled: true },
    });
  },

  async findAllEnabled() {
    return strapi.documents("api::node-type.node-type").findMany({
      filters: { enabled: true },
    });
  },
}));
```

- [ ] **Step 5: EventDefinition Schema**

File: `pulse-platform/strapi/src/api/event-definition/content-types/event-definition/schema.json`
```json
{
  "kind": "collectionType",
  "collectionName": "event_definitions",
  "info": {
    "singularName": "event-definition",
    "pluralName": "event-definitions",
    "displayName": "EventDefinition",
    "description": "事件定义——事件总线可配置的事件源和事件类型"
  },
  "options": { "draftAndPublish": false },
  "attributes": {
    "name": { "type": "string", "required": true, "unique": true, "maxLength": 100 },
    "event_type": { "type": "string", "required": true, "maxLength": 100 },
    "source": {
      "type": "enumeration",
      "enum": ["strapi-lifecycle", "webhook", "cron", "rabbitmq", "mcp"],
      "default": "strapi-lifecycle",
      "required": true
    },
    "content_type": { "type": "string", "maxLength": 255 },
    "description": { "type": "text" },
    "enabled": { "type": "boolean", "default": true },
    "payload_schema": { "type": "json" }
  }
}
```

- [ ] **Step 6: EventDefinition Controller/Routes/Service**

File: `pulse-platform/strapi/src/api/event-definition/controllers/event-definition.ts`
```typescript
import { factories } from "@strapi/strapi";

export default factories.createCoreController("api::event-definition.event-definition");
```

File: `pulse-platform/strapi/src/api/event-definition/routes/event-definition.ts`
```typescript
export default {
  routes: [
    { method: "GET", path: "/event-definitions", handler: "event-definition.find", config: { policies: [], auth: false } },
    { method: "GET", path: "/event-definitions/:id", handler: "event-definition.findOne", config: { policies: [], auth: false } },
    { method: "POST", path: "/event-definitions", handler: "event-definition.create", config: { policies: [], auth: false } },
    { method: "PUT", path: "/event-definitions/:id", handler: "event-definition.update", config: { policies: [], auth: false } },
    { method: "DELETE", path: "/event-definitions/:id", handler: "event-definition.delete", config: { policies: [], auth: false } },
  ],
};
```

File: `pulse-platform/strapi/src/api/event-definition/services/event-definition.ts`
```typescript
import { factories } from "@strapi/strapi";

export default factories.createCoreService("api::event-definition.event-definition", ({ strapi }) => ({
  async findByEventType(eventType: string, source?: string) {
    const filters: Record<string, any> = { event_type: eventType, enabled: true };
    if (source) filters.source = source;
    return strapi.documents("api::event-definition.event-definition").findMany({ filters });
  },
}));
```

- [ ] **Step 7: 验证所有新 Content-Type**

Run:
```bash
# 创建 MCP Server Registry
curl -X POST http://localhost:1337/api/mcp-server-registries \
  -H "Content-Type: application/json" \
  -d '{"data":{"name":"local-filesystem","transport":"stdio","command":"npx","args":["-y","@anthropic/mcp-server-filesystem","."],"enabled":false}}'

# 创建 NodeType
curl -X POST http://localhost:1337/api/node-types \
  -H "Content-Type: application/json" \
  -d '{"data":{"type":"start","label":"开始","category":"flow","icon":"play","description":"流程入口","config_schema":{"type":"object","properties":{}}}}'

# 创建 EventDefinition
curl -X POST http://localhost:1337/api/event-definitions \
  -H "Content-Type: application/json" \
  -d '{"data":{"name":"Article Created","event_type":"article.created","source":"strapi-lifecycle","content_type":"api::article.article"}}'
```
Expected: 三个请求都返回 HTTP 201

- [ ] **Step 8: Commit**

```bash
git add pulse-platform/strapi/src/api/mcp-server-registry/ pulse-platform/strapi/src/api/node-type/ pulse-platform/strapi/src/api/event-definition/
git commit -m "feat: add MCPServerRegistry, NodeType, EventDefinition Content-Types"
```

---

### Task 7: 生命周期钩子 + RabbitMQ 事件发布

**Files:**
- Create: `pulse-platform/strapi/src/extensions/lifecycle-hooks.ts`
- Modify: `pulse-platform/strapi/config/server.ts` (加载钩子)

- [ ] **Step 1: 创建 RabbitMQ 连接模块**

File: `pulse-platform/strapi/src/extensions/lifecycle-hooks.ts`
```typescript
import amqp from "amqplib";

let connection: amqp.Connection | null = null;
let channel: amqp.Channel | null = null;

const EXCHANGE = "pulse.events";
const QUEUE_INSTANCE_START = "pulse.instance.start";

async function getRabbitMQChannel(): Promise<amqp.Channel> {
  if (channel) return channel;

  const host = process.env.RABBITMQ_HOST || "localhost";
  const port = parseInt(process.env.RABBITMQ_PORT || "5672", 10);
  const user = process.env.RABBITMQ_USER || "pulse";
  const password = process.env.RABBITMQ_PASSWORD || "pulse_dev";

  const url = `amqp://${user}:${password}@${host}:${port}`;

  connection = await amqp.connect(url);
  connection.on("error", (err) => {
    console.error("[pulse] RabbitMQ connection error:", err.message);
    channel = null;
    connection = null;
  });
  connection.on("close", () => {
    console.warn("[pulse] RabbitMQ connection closed, will reconnect on next publish");
    channel = null;
    connection = null;
  });

  channel = await connection.createChannel();
  await channel.assertExchange(EXCHANGE, "topic", { durable: true });
  await channel.assertQueue(QUEUE_INSTANCE_START, { durable: true });
  await channel.bindQueue(QUEUE_INSTANCE_START, EXCHANGE, "instance.start");

  console.log("[pulse] RabbitMQ connected, exchange and queue ready");
  return channel;
}

async function publishEvent(routingKey: string, payload: Record<string, any>): Promise<void> {
  try {
    const ch = await getRabbitMQChannel();
    const message = Buffer.from(JSON.stringify({
      ...payload,
      timestamp: new Date().toISOString(),
    }));
    ch.publish(EXCHANGE, routingKey, message, { persistent: true });
    console.log(`[pulse] Event published: ${routingKey}`, payload);
  } catch (err) {
    console.error("[pulse] Failed to publish event:", err);
  }
}

export async function publishStrapiEvent(
  eventType: string,
  contentType: string,
  entity: Record<string, any>,
  previousEntity: Record<string, any> | null
): Promise<void> {
  const payload = {
    event_type: eventType,
    content_type: contentType,
    entity_id: entity.id || entity.documentId,
    entity,
    previous_entity: previousEntity,
  };

  await publishEvent("strapi.lifecycle", payload);
}

export default {
  async bootstrap({ strapi }: { strapi: any }) {
    console.log("[pulse] Lifecycle hooks bootstrap started");

    try {
      await getRabbitMQChannel();
    } catch (err) {
      console.error("[pulse] Failed to connect to RabbitMQ on bootstrap:", err);
    }

    const contentTypes = strapi.contentTypes;
    for (const [uid, ct] of Object.entries(contentTypes)) {
      if (uid.startsWith("admin::") || uid.startsWith("plugin::")) continue;
      if (ct.uid && ct.uid.startsWith("api::")) {
        strapi.db.lifecycles.subscribe({
          models: [ct.uid],

          async afterCreate(event: any) {
            await publishStrapiEvent(
              `${ct.info.singularName}.created`,
              ct.uid,
              event.result,
              null
            );
          },

          async afterUpdate(event: any) {
            await publishStrapiEvent(
              `${ct.info.singularName}.updated`,
              ct.uid,
              event.result,
              event.params?.data ? { ...event.result, ...event.params.data } : event.result
            );
          },

          async afterDelete(event: any) {
            await publishStrapiEvent(
              `${ct.info.singularName}.deleted`,
              ct.uid,
              event.result,
              null
            );
          },
        });
      }
    }

    console.log("[pulse] Lifecycle hooks registered for all Content-Types");
  },
};
```

- [ ] **Step 2: 注册 bootstrap 函数**

File: `pulse-platform/strapi/config/server.ts`
```typescript
export default ({ env }) => ({
  host: env("HOST", "0.0.0.0"),
  port: env.int("PORT", 1337),
  app: {
    keys: env.array("APP_KEYS", ["pulse-dev-key-1", "pulse-dev-key-2"]),
  },
});
```

如果文件已存在，确保 `strapi.ts` 或 `app.ts` 中加载了扩展：
File: `pulse-platform/strapi/src/index.ts`（若不存在则创建）
```typescript
import lifecycleHooks from "./extensions/lifecycle-hooks";

export default {
  async bootstrap({ strapi }: { strapi: any }) {
    await lifecycleHooks.bootstrap({ strapi });
  },
};
```

- [ ] **Step 3: 验证生命周期钩子**

Run:
```bash
# 重启 Strapi
cd pulse-platform/strapi && npm run develop
```
观察启动日志，确认出现 `[pulse] RabbitMQ connected` 和 `[pulse] Lifecycle hooks registered`

然后创建一条 Workflow 记录：
```bash
curl -X POST http://localhost:1337/api/workflows \
  -H "Content-Type: application/json" \
  -d '{"data":{"name":"Hook Test","nodes":[{"id":"s","type":"start","label":"S","position":{"x":0,"y":0},"config":{}}],"edges":[]}}'
```

检查 RabbitMQ 管理面板 http://localhost:15672（pulse/pulse_dev），查看 Queues → `pulse.instance.start` 是否有消息流动。
或者用命令行检查：
```bash
curl -s -u pulse:pulse_dev http://localhost:15672/api/queues/%2F/pulse.instance.start | python3 -c "import sys,json; d=json.load(sys.stdin); print(f'messages: {d.get(\"messages\",0)}')"
```

- [ ] **Step 4: Commit**

```bash
git add pulse-platform/strapi/src/extensions/ pulse-platform/strapi/src/index.ts pulse-platform/strapi/config/
git commit -m "feat: add lifecycle hooks with RabbitMQ event publishing"
```

---

### Task 8: RBAC 权限配置 + 种子数据

**Files:**
- Create: `pulse-platform/strapi/src/extensions/rbac-setup.ts`
- Modify: `pulse-platform/strapi/src/index.ts`

- [ ] **Step 1: 创建 RBAC 初始化脚本**

File: `pulse-platform/strapi/src/extensions/rbac-setup.ts`
```typescript
export async function setupRBAC({ strapi }: { strapi: any }) {
  console.log("[pulse] Setting up RBAC roles...");

  const roleService = strapi.admin.services.role;
  if (!roleService) {
    console.warn("[pulse] Admin role service not available, skipping RBAC setup");
    return;
  }

  const existingRoles = await roleService.find();
  const roleNames = existingRoles.map((r: any) => r.name);

  if (!roleNames.includes("Workflow Designer")) {
    await roleService.create({
      name: "Workflow Designer",
      description: "可创建、编辑、删除工作流定义，查看所有实例",
    });
    console.log("[pulse] Created role: Workflow Designer");
  }

  if (!roleNames.includes("Workflow Viewer")) {
    await roleService.create({
      name: "Workflow Viewer",
      description: "只读工作流定义和实例",
    });
    console.log("[pulse] Created role: Workflow Viewer");
  }

  console.log("[pulse] RBAC setup complete");
}
```

- [ ] **Step 2: 创建种子数据脚本（内置节点类型）**

File: `pulse-platform/strapi/src/extensions/seed-node-types.ts`
```typescript
export async function seedNodeTypes({ strapi }: { strapi: any }) {
  console.log("[pulse] Seeding built-in node types...");

  const builtInTypes = [
    { type: "start", label: "开始", category: "flow", icon: "play", config_schema: { type: "object", properties: {} } },
    { type: "end", label: "结束", category: "flow", icon: "stop", config_schema: { type: "object", properties: {} } },
    { type: "condition", label: "条件判断", category: "flow", icon: "code-branch",
      config_schema: { type: "object", properties: { expression: { type: "string", title: "条件表达式" } }, required: ["expression"] } },
    { type: "parallel", label: "并行分支", category: "flow", icon: "sitemap",
      config_schema: { type: "object", properties: { branches: { type: "array", title: "分支列表", items: { type: "string" } } } } },
    { type: "join", label: "汇聚", category: "flow", icon: "object-group",
      config_schema: { type: "object", properties: { strategy: { type: "string", title: "汇聚策略", enum: ["ALL", "ANY", "N"] }, n: { type: "integer", title: "N值", minimum: 1 } } } },
    { type: "sub-workflow", label: "子流程", category: "flow", icon: "project-diagram",
      config_schema: { type: "object", properties: { workflow_key: { type: "string", title: "目标工作流 Key" } }, required: ["workflow_key"] } },
    { type: "strapi-entity", label: "内容操作", category: "content", icon: "database",
      config_schema: { type: "object", properties: { content_type: { type: "string", title: "Content-Type" }, entity_id: { type: "string", title: "实体ID或模板" }, operation: { type: "string", title: "操作", enum: ["create", "update", "delete", "publish", "unpublish"] }, fields: { type: "object", title: "字段映射" } }, required: ["content_type", "operation"] } },
    { type: "content-transform", label: "内容转换", category: "content", icon: "exchange-alt",
      config_schema: { type: "object", properties: { mappings: { type: "array", title: "字段映射", items: { type: "object", properties: { from: { type: "string" }, to: { type: "string" } } } } } } },
    { type: "ai-task", label: "AI 任务", category: "ai", icon: "brain",
      config_schema: { type: "object", properties: { mcp_server: { type: "string", title: "MCP Server" }, system_prompt: { type: "string", title: "系统提示词" }, user_prompt_template: { type: "string", title: "用户提示词模板" }, output_schema: { type: "object", title: "输出结构" }, result_mapping: { type: "object", title: "结果映射" } }, required: ["mcp_server", "user_prompt_template"] } },
    { type: "ai-classify", label: "AI 分类", category: "ai", icon: "tags",
      config_schema: { type: "object", properties: { mcp_server: { type: "string", title: "MCP Server" }, content_field: { type: "string", title: "内容字段" }, categories: { type: "array", title: "分类选项", items: { type: "string" } }, result_field: { type: "string", title: "结果写入字段" } }, required: ["mcp_server", "content_field", "categories"] } },
    { type: "ai-translate", label: "AI 翻译", category: "ai", icon: "language",
      config_schema: { type: "object", properties: { mcp_server: { type: "string", title: "MCP Server" }, source_field: { type: "string", title: "源字段" }, target_language: { type: "string", title: "目标语言" }, target_field: { type: "string", title: "目标字段" } }, required: ["mcp_server", "source_field", "target_language"] } },
    { type: "ai-content-generate", label: "AI 内容生成", category: "ai", icon: "pen",
      config_schema: { type: "object", properties: { mcp_server: { type: "string", title: "MCP Server" }, title_field: { type: "string", title: "标题字段" }, outline_field: { type: "string", title: "概要字段" }, output_field: { type: "string", title: "生成内容写入字段" } }, required: ["mcp_server", "title_field"] } },
    { type: "user-task", label: "人工审批", category: "human", icon: "user-check",
      config_schema: { type: "object", properties: { assignee_role: { type: "string", title: "审批角色" }, form_schema: { type: "object", title: "审批表单 Schema" }, actions: { type: "array", title: "操作选项", items: { type: "string" } } }, required: ["actions"] } },
    { type: "notification", label: "通知", category: "human", icon: "bell",
      config_schema: { type: "object", properties: { channel: { type: "string", title: "通知渠道", enum: ["email", "sms", "in-app", "webhook"] }, template: { type: "string", title: "消息模板" }, recipients: { type: "array", title: "接收者", items: { type: "string" } } }, required: ["channel", "template"] } },
    { type: "mcp-tool", label: "MCP 工具", category: "integration", icon: "plug",
      config_schema: { type: "object", properties: { mcp_server: { type: "string", title: "MCP Server" }, tool: { type: "string", title: "工具名" }, arguments: { type: "object", title: "参数映射" }, result_mapping: { type: "object", title: "结果映射" } }, required: ["mcp_server", "tool"] } },
    { type: "webhook", label: "Webhook", category: "integration", icon: "globe",
      config_schema: { type: "object", properties: { url: { type: "string", title: "URL" }, method: { type: "string", title: "HTTP 方法", enum: ["GET", "POST", "PUT", "DELETE"] }, headers: { type: "object", title: "请求头" }, body_template: { type: "string", title: "请求体模板" }, response_mapping: { type: "object", title: "响应映射" } }, required: ["url", "method"] } },
    { type: "timer", label: "定时器", category: "schedule", icon: "clock",
      config_schema: { type: "object", properties: { delay_seconds: { type: "integer", title: "延迟秒数", minimum: 1 } }, required: ["delay_seconds"] } },
    { type: "wait-event", label: "等待事件", category: "schedule", icon: "hourglass",
      config_schema: { type: "object", properties: { event_type: { type: "string", title: "事件类型" }, match_condition: { type: "object", title: "匹配条件" }, timeout_seconds: { type: "integer", title: "超时秒数", minimum: 1 } }, required: ["event_type", "timeout_seconds"] } },
  ];

  for (const nt of builtInTypes) {
    const existing = await strapi.documents("api::node-type.node-type").findMany({
      filters: { type: nt.type },
      limit: 1,
    });
    if (existing.length === 0) {
      await strapi.documents("api::node-type.node-type").create({ data: nt });
      console.log(`[pulse] Seeded node type: ${nt.type}`);
    }
  }

  console.log("[pulse] Node types seeding complete");
}
```

- [ ] **Step 3: 更新 index.ts 集成 RBAC 和种子数据**

Modify: `pulse-platform/strapi/src/index.ts`
```typescript
import lifecycleHooks from "./extensions/lifecycle-hooks";
import { setupRBAC } from "./extensions/rbac-setup";
import { seedNodeTypes } from "./extensions/seed-node-types";

export default {
  async bootstrap({ strapi }: { strapi: any }) {
    await lifecycleHooks.bootstrap({ strapi });
    await setupRBAC({ strapi });
    await seedNodeTypes({ strapi });
  },
};
```

- [ ] **Step 4: 验证种子数据和 RBAC**

重启 Strapi：
Run: `cd pulse-platform/strapi && npm run develop`

验证节点类型已自动创建：
Run: `curl http://localhost:1337/api/node-types | python3 -c "import sys,json; data=json.load(sys.stdin); print(f'node types: {len(data.get(\"data\",[]))}')"`
Expected: `node types: 17`

验证角色已创建（需要 Strapi admin API）：
Run:
```bash
# 先登录获取 token
curl -X POST http://localhost:1337/admin/login \
  -H "Content-Type: application/json" \
  -d '{"email":"admin@example.com","password":"your-admin-password"}'
# 然后查角色列表
curl http://localhost:1337/admin/roles \
  -H "Authorization: Bearer <token>"
```
Expected: 角色列表包含 `Workflow Designer` 和 `Workflow Viewer`

- [ ] **Step 5: Commit**

```bash
git add pulse-platform/strapi/src/extensions/rbac-setup.ts pulse-platform/strapi/src/extensions/seed-node-types.ts pulse-platform/strapi/src/index.ts
git commit -m "feat: add RBAC roles and built-in node type seed data"
```

---

### Task 9: 端到端集成验证

- [ ] **Step 1: 全栈启动**

Run: `cd pulse-platform && docker compose up -d`
Expected: 三个容器启动成功

- [ ] **Step 2: 健康检查**

Run:
```bash
# Strapi
curl -s http://localhost:1337/_health || echo "Strapi not ready"

# PostgreSQL
docker exec pulse-postgres pg_isready -U pulse -d pulse

# RabbitMQ
curl -s -u pulse:pulse_dev http://localhost:15672/api/overview | python3 -c "import sys,json; d=json.load(sys.stdin); print(f'RabbitMQ OK, version: {d.get(\"rabbitmq_version\",\"unknown\")}')"
```
Expected: 三个检查全部通过

- [ ] **Step 3: 完整流程验证**

```bash
# 1. 创建 Workflow 定义
WORKFLOW=$(curl -s -X POST http://localhost:1337/api/workflows \
  -H "Content-Type: application/json" \
  -d '{
    "data": {
      "name": "E2E Test Workflow",
      "key": "e2e-test",
      "enabled": true,
      "nodes": [
        {"id":"start","type":"start","label":"开始","position":{"x":100,"y":100},"config":{}},
        {"id":"condition","type":"condition","label":"判断","position":{"x":100,"y":200},"config":{"expression":"context.score > 80"}},
        {"id":"end_ok","type":"end","label":"通过","position":{"x":300,"y":200},"config":{}},
        {"id":"end_fail","type":"end","label":"拒绝","position":{"x":0,"y":300},"config":{}}
      ],
      "edges": [
        {"id":"e1","source":"start","target":"condition"},
        {"id":"e2","source":"condition","target":"end_ok","label":"通过","condition":"true"},
        {"id":"e3","source":"condition","target":"end_fail","label":"拒绝","condition":"false"}
      ],
      "trigger_config": {"type":"strapi-lifecycle","content_type":"api::workflow.workflow","event":"workflow.created"},
      "category": "content"
    }
  }')
echo "Workflow created: $(echo $WORKFLOW | python3 -c 'import sys,json; print(json.load(sys.stdin)["data"]["documentId"])')"

# 2. 创建的 Workflow 触发了自己的 afterCreate 钩子
#    检查 RabbitMQ 中是否有消息
sleep 2
curl -s -u pulse:pulse_dev http://localhost:15672/api/queues/%2F/pulse.instance.start | python3 -c "import sys,json; d=json.load(sys.stdin); print(f'Queue messages: {d.get(\"messages\",0)}, consumers: {d.get(\"consumers\",0)}')"

# 3. 验证所有 API 端点
echo "--- API 验证 ---"
echo -n "workflows: "; curl -s http://localhost:1337/api/workflows | python3 -c "import sys,json; print(len(json.load(sys.stdin).get('data',[])))"
echo -n "node-types: "; curl -s http://localhost:1337/api/node-types | python3 -c "import sys,json; print(len(json.load(sys.stdin).get('data',[])))"
echo -n "mcp-server-registries: "; curl -s http://localhost:1337/api/mcp-server-registries | python3 -c "import sys,json; print(len(json.load(sys.stdin).get('data',[])))"
echo -n "event-definitions: "; curl -s http://localhost:1337/api/event-definitions | python3 -c "import sys,json; print(len(json.load(sys.stdin).get('data',[])))"
```
Expected: 所有 API 正常响应，队列中有消息

- [ ] **Step 4: Commit**

```bash
git add -A
git commit -m "feat: complete Plan 1 — infrastructure, Strapi models, lifecycle hooks, RBAC, seed data"
```

---

## Plan 1 完成检查清单

- [ ] Docker Compose 三服务正常运行
- [ ] 6 个 Content-Type (Workflow, WorkflowInstance, NodeExecution, MCPServerRegistry, NodeType, EventDefinition) CRUD API 可用
- [ ] 乐观锁 (lock_version) 并发控制正常工作
- [ ] 生命周期钩子向 RabbitMQ 发布事件
- [ ] 17 个内置节点类型种子数据已创建
- [ ] RBAC 角色 Workflow Designer / Workflow Viewer 已创建
- [ ] E2E 流程：创建 Workflow → 钩子触发 → RabbitMQ 消息入队 跑通
