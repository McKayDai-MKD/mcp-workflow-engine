# Pulse 自包含节点补全设计（content-transform + webhook）

> 日期：2026-08-12
> 状态：已批准（用户 2026-08-12 确认）
> 范围：单元 A —— 两个自包含节点，无新基础设施依赖

## 背景

`docs/AUDIT.md` 标记 content-transform（⚠️ 半成品）只做字段映射、无格式转换/数据清洗；webhook（🧱 占位）只记录配置、不发真实 HTTP 请求。本设计补齐这两个节点，使其真实可跑。

## 1. content-transform

### 现状
`ContentTransformHandler` 只支持 `mappings: [{from, to}]` 的字段复制。

### 目标
在字段映射基础上，增加格式转换（transform）与数据清洗（default 兜底）。

### 配置
扩展 `mappings` 每一项，新增两个可选字段（向后兼容，老配置不传即行为不变）：

```json
{ "from": "source", "to": "target", "transform": "string|number|boolean|json", "default": "fallback" }
```

- `transform`（可选）：
  - `string`：`value.toString()`
  - `number`：Int 或 Double 强制转换
  - `boolean`：解析 `true`/`"true"`/`false`/`"false"`（不区分大小写）
  - `json`：源是 String → 用 Jackson 解析成 Map/List；源是对象 → 序列化成 JSON 字符串
- `default`（可选）：源字段在 context 中缺失或为 null 时，写入 default 值（null 清洗）

### 前端
更新 `seed-node-types.ts` 中 content-transform 的 `config_schema`，在 mappings 的 item 里加 `transform`（enum）与 `default` 属性。

### 测试
- transform 各类型（string/number/boolean/json）
- default 兜底（缺失 + null 两种情况）
- 空 mappings → 空 output
- 向后兼容（不传 transform/default）

## 2. webhook

### 现状
`WebhookHandler` 只把 url/method 写进 context，不发送请求。

### 目标
真实发送 HTTP 请求，返回响应并做字段映射。

### 实现
用 JDK 内置 `java.net.http.HttpClient`（零新依赖，同步调用）：

- `url`、`body_template`、`headers` 值走 `TemplateInterpolator` 插值
- `method`：GET/POST/PUT/DELETE；POST/PUT 用 `body_template`（插值后）作 body；GET/DELETE 无 body
- 响应：
  - 2xx → 成功；按 `response_mapping`（响应 JSON 字段路径 → 输出 key）写 output；输出保留 `webhook_triggered=true`、`webhook_status`、`url`、`method`（兼容现有字段）
  - 非 2xx 或网络异常 → `NodeResult.failed(...)`
- 超时：默认 10s（硬编码）

### 前端
`config_schema` 已有 `url/method/headers/body_template/response_mapping`，无需改动。

### 测试
用 JDK 内置 `com.sun.net.httpserver.HttpServer` 起本地 mock server，验证：
- POST 请求带正确 body/header
- 2xx 响应 + response_mapping 映射
- 非 2xx → failed
- 无 url → failed
- 改写现有 `WebhookHandlerTest`（原指向 example.com 的用例会真发请求）

## 决策记录

1. content-transform 的 transform 类型集合 = string/number/boolean/json（date 等 YAGNI）
2. webhook 非 2xx 直接 fail 节点（符合「外部调用失败即失败」语义）
3. webhook 用 JDK 内置 HttpClient（零新依赖，避免引入 micronaut-http-client / reactor-netty）
