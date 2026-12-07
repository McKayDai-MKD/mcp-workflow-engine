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
      config_schema: { type: "object", properties: { mappings: { type: "array", title: "字段映射", items: { type: "object", properties: { from: { type: "string" }, to: { type: "string" }, transform: { type: "string", title: "格式转换", enum: ["string", "number", "boolean", "json"] }, default: { type: "string", title: "兜底值（源字段缺失/null 时）" } } } } } } },
    { type: "ai-task", label: "AI 任务", category: "ai", icon: "brain",
      config_schema: { type: "object", properties: { system_prompt: { type: "string", title: "系统提示词" }, user_prompt_template: { type: "string", title: "提示词模板", description: "用 {{key}} 插值 context，结果写入 ai_result" } }, required: ["user_prompt_template"] } },
    { type: "ai-classify", label: "AI 分类", category: "ai", icon: "tags",
      config_schema: { type: "object", properties: { system_prompt: { type: "string", title: "系统提示词" }, user_prompt_template: { type: "string", title: "提示词模板", description: "用 {{key}} 插值 context，结果写入 ai_result" } }, required: ["user_prompt_template"] } },
    { type: "ai-translate", label: "AI 翻译", category: "ai", icon: "language",
      config_schema: { type: "object", properties: { system_prompt: { type: "string", title: "系统提示词" }, user_prompt_template: { type: "string", title: "提示词模板", description: "用 {{key}} 插值 context，结果写入 ai_result" } }, required: ["user_prompt_template"] } },
    { type: "ai-content-generate", label: "AI 内容生成", category: "ai", icon: "pen",
      config_schema: { type: "object", properties: { system_prompt: { type: "string", title: "系统提示词" }, user_prompt_template: { type: "string", title: "提示词模板", description: "用 {{key}} 插值 context，结果写入 ai_result" } }, required: ["user_prompt_template"] } },
    { type: "user-task", label: "人工审批", category: "human", icon: "user-check",
      config_schema: { type: "object", properties: { assignee_role: { type: "string", title: "审批角色" }, form_schema: { type: "object", title: "审批表单 Schema" }, actions: { type: "array", title: "操作选项", description: "每个操作选项需对应一条出边，出边 condition 等于选项值", items: { type: "string" } } }, required: ["actions"] } },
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
