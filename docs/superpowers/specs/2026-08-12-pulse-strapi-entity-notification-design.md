# Pulse strapi-entity + notification 设计

> 日期：2026-08-12
> 状态：已批准（用户 2026-08-12 确认）
> 范围：单元 D —— strapi-entity（内容操作）真实 CRUD + notification（通知）模板插值记录

## 1. strapi-entity（REST API）

用 JDK `HttpClient` 调 Strapi REST API（与 webhook 一致）。

- 环境变量：`STRAPI_URL`（默认 `http://localhost:1337`）、`STRAPI_TOKEN`（空则不传 Authorization）。
- config：`content_type`、`operation`（create/update/delete/publish/unpublish）、`entity_id`、`fields`（字段值走 `TemplateInterpolator` 插值）。
- 映射：
  - create → `POST /api/{content_type}` body `{ data: fields }`
  - update → `PUT /api/{content_type}/{entity_id}` body `{ data: fields }`
  - delete → `DELETE /api/{content_type}/{entity_id}`
  - publish → `POST /api/{content_type}/{entity_id}/actions/publish`
  - unpublish → `POST /api/{content_type}/{entity_id}/actions/unpublish`
- 2xx → 成功（output 记 operation/content_type/entity_id/status_code）；非 2xx 或异常 → `failed`。

## 2. notification（in-app 记录）

- `channel`（email/sms/in-app/webhook）、`template`、`recipients`。
- 模板 + 收件人走 `TemplateInterpolator` 插值。
- 结构化记录 `last_notification`（channel/message/recipients/sent_at）到 output；真实投递（email SMTP / SMS / push）defer。

## 决策记录

1. strapi-entity 用 REST API（尊重生命周期钩子，避免直写 DB 的 draft/publish 表脆弱性）。
2. notification 只做模板插值 + 结构化记录，真实投递 defer。
3. 前端 `config_schema` 无需改动（seed 已含所需字段）。

## 测试边界

- strapi-entity：用本地 `HttpServer` mock Strapi API 验证请求路径/body/header/非 2xx。
- notification：纯逻辑（插值 + 记录）可单测。
