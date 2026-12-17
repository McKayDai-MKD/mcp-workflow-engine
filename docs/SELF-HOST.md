# 从零恢复运行环境

这套东西有两个可独立运行的部分：`engine/`（工作流引擎，Kotlin）和 `platform/`（Strapi 后台 + 可视化编辑器）。
只有两个都起来，才能在浏览器里拖流程、让引擎去跑。

**顺序很重要**：`platform/packages/workflow-editor` 必须先 build，Strapi 依赖它的 `dist`。

## 前置

| 依赖 | 版本 | 用途 |
|---|---|---|
| JDK | 17+ | 编译/运行 engine |
| Node.js | 20+ | Strapi 与编辑器 |
| Docker | 20+ | PostgreSQL 16 与 RabbitMQ 4（也可用本机已装的） |

Gradle 不用装，`engine/gradlew` 自带 wrapper（8.11）。

## 一、起数据库与消息队列

```bash
cd platform
docker compose up -d postgres rabbitmq
```

- PostgreSQL：`localhost:5432`，库 `pulse`，用户 `pulse` / 密码 `pulse_dev`（在 compose 里写死，生产环境请改）
- RabbitMQ：`localhost:5672`，管理台 `localhost:15672`

等它们健康：`docker compose ps` 里 postgres 显示 healthy。

## 二、构建可视化编辑器（**不能跳过**）

```bash
cd packages/workflow-editor
npm install
npm run build
ls dist    # 应该看到 index.js / index.mjs / style.css
```

Strapi 的 `package.json` 里 `@pulse/workflow-editor` 指向 `file:../packages/workflow-editor`，
而包的 `main` 指向 `dist/index.js`。**没 build 就装 Strapi，后台能起来，但 Workflow Editor 页面会空白或报错。**

## 三、起 Strapi

```bash
cd ../../strapi
cp .env.example .env
```

`.env` 里这些必须换掉（`openssl rand -base64 16` 生成即可）：

```bash
APP_KEYS=$(openssl rand -base64 16),$(openssl rand -base64 16),$(openssl rand -base64 16),$(openssl rand -base64 16)
API_TOKEN_SALT=$(openssl rand -base64 16)
ADMIN_JWT_SECRET=$(openssl rand -base64 16)
TRANSFER_TOKEN_SALT=$(openssl rand -base64 16)
JWT_SECRET=$(openssl rand -base64 16)
ENCRYPTION_KEY=$(openssl rand -base64 16)
```

数据库连接加上（`.env.example` 里没有，Docker 部署时才由 compose 注入）：

```bash
DATABASE_CLIENT=postgres
DATABASE_HOST=127.0.0.1
DATABASE_PORT=5432
DATABASE_NAME=pulse
DATABASE_USERNAME=pulse
DATABASE_PASSWORD=pulse_dev
```

然后：

```bash
npm install
npm run develop        # 开发模式，改代码自动重载
# 或生产模式：
npm run build && npm start
```

首次启动会自动建表（content-type 同步），表建完就能用。

**首次访问 `http://localhost:1337/admin` 会要求创建管理员账号。** 建完就是超级管理员。

## 四、编译引擎

```bash
cd ../../engine
./gradlew build          # 首次会拉 Gradle 与依赖，3–5 分钟
```

只要编译：

```bash
./gradlew compileKotlin
```

跑测试：

```bash
./gradlew :executor:test
./gradlew :eventbus:test
```

引擎要用起来还需要 `MCP_SERVER_*` / LLM key 之类，见 `docs/HANDOFF.md` 与 `engine/docker-compose.yml`。

## 验证

1. `http://localhost:1337/admin` 能登录
2. 左侧导航出现 **Workflow Editor**
3. 进去后在顶部下拉框选一条 workflow，画布应显示节点与连线
4. `./gradlew compileKotlin` 输出 `BUILD SUCCESSFUL`

## 必须自备、仓库里没有的东西

| 东西 | 说明 |
|---|---|
| Strapi 的 6 个密钥 | 见上，必须自己生成；`.env.example` 里是 `tobemodified` 占位 |
| LLM API key | 只有 `ai-*` 类节点执行时才需要，在 Strapi 里配置，不写进 `.env` |
| workflow 定义 | 启动时会自动写入**内置节点类型**和**一条示例工作流**（见下面「自动播种的示例工作流」）。其余工作流需要自己在 Content Manager 建，或用 `docs/demo/` 的脚本灌 |

## 自动播种的示例工作流

Strapi 每次启动时，`platform/strapi/src/index.ts` 里的 bootstrap 会依次执行几段播种脚本：先把内置节点类型写进 `node-type`，再写入一条名为 **「content-brief 定制页面生成」** 的工作流。

节点类型是引擎自带的，任何部署都需要。**那条工作流不是**：它是为原先那套内部系统写的，依赖两个不在本仓库里、也没有开源的外部服务：

| 工作流里写死的地址 | 是什么 | 自建部署时 |
|---|---|---|
| `http://site-strapi:1340/api/site-engine/content/build` | 内部 CMS 上的建页接口（「site-engine」是那个实例里一个插件的名字） | 不存在，节点执行到这里会失败 |
| `http://site-strapi:1340/api/content-briefs/{{documentId}}` | 同一个实例上登记内容需求（content-brief）的集合 | 同上 |

它还要求引擎进程里有 `SITE_INTERNAL_SECRET` 和 `SITE_CMS_TOKEN` 两个环境变量，运行时通过 `{{env:…}}` 注入。

这条工作流只有收到 `content-brief.created` 这个 webhook 事件才会启动，而发这个事件的是那套内部系统里的站点管理服务。自己部署时没有任何东西会触发它，留着不影响其他流程；不打算用，就在 Content Manager 里把它停用或删除。

> 别认错：GitHub 上的 [site-engine](https://github.com/McKayDai-MKD/site-engine) 是用 Java 写的多站点渲染引擎，和上面那个建页接口只是名字相近，没有代码关系。

## 常见失败

**后台登录页能开，但输密码没反应 / 页面一直白**
Develop 模式（Vite dev server）在**无头浏览器**里有时不执行 JS（实测 headless Chrome 等 60 秒页面仍不渲染，
且不报错）。人在正常浏览器里访问通常没问题；如果遇到，改用 `npm run build && npm start` 生产模式。

**Workflow Editor 打开是空白**
两种原因，按顺序排：
1. `packages/workflow-editor/dist` 不存在 → 回到第二步 build
2. 没有 workflow 数据 → 在顶部下拉框选一条；库里一条都没有就去 Content Manager 新建

**Strapi 起不来，报数据库连接失败**
`DATABASE_*` 没填或 postgres 还没 healthy。先 `docker compose ps` 确认，再重启 Strapi。

**`docker build -f strapi/Dockerfile` 失败**
构建上下文必须是 `platform/`（不是 `platform/strapi/`），因为 Dockerfile 要 COPY `packages/`：

```bash
cd platform
docker build -f strapi/Dockerfile -t pulse-strapi:0.1.0 .
```

**Gradle 卡在下载**
`gradlew` 首次要下 8.11 发行包（~130 MB）。网络慢就等，或者预先放好 `~/.gradle/wrapper/dists/`。

## 哪些东西不用备份

- `engine/build/`、`engine/*/build/`、`engine/.gradle/` —— 编译产物
- `platform/strapi/dist/`、`platform/strapi/build/`、`.cache/` —— 构建缓存
- 各处 `node_modules/`

要保留的：PostgreSQL 数据卷（`pgdata`）、`platform/strapi/.env`、你在 Content Manager 里录的 workflow。
