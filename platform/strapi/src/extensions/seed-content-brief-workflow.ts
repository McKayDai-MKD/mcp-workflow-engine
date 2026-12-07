/**
 * 播种 content-brief 定制页面生成工作流（Phase 2 集成）。
 *
 * 触发：site-manager 建单后 POST /webhook/content-brief.created（payload: documentId/site/contentType/brief）。
 * 节点链：
 *   start → ai-content-generate（LLM 把 brief 编排成 content/build 请求体 JSON，写入 ai_result）
 *         → webhook(build：POST site-strapi content/build，x-internal-secret，body=ai_result，response_mapping 捕获 documentId→page_document_id)
 *         → webhook(writeback：PUT site-strapi content-briefs/{documentId} status=done + resultPage=page_document_id，Bearer CMS_TOKEN)
 *         → end
 *
 * 密钥（x-internal-secret / CMS_TOKEN）通过 {{env:VAR}} 在运行时从引擎进程环境变量注入，不硬编码进工作流定义。
 * 依赖的引擎侧改动：TemplateInterpolator 支持 {{env:VAR}}。
 *
 * 注意：错误路径（LLM/建页失败）不在此工作流内回写 failed，交由 site-manager 的 stale-brief reaper 兜底（标 failed）。
 */
export async function seedContentBriefWorkflow({ strapi }: { strapi: any }) {
  const uid = "api::workflow.workflow";
  const name = "content-brief 定制页面生成";
  const existing = await strapi.documents(uid).findFirst({ filters: { name } });

  const workflow = {
    name,
    key: "content-brief-page-generate",
    description: "跨境站点定制页面生成：content-brief.created → AI 编排 → content/build 建页 → 回写 done",
    category: "content",
    enabled: true,
    version: 1,
    trigger_config: { type: "webhook", event: "content-brief.created" },
    nodes: [
      { id: "start", type: "start", label: "开始" },
      {
        id: "gen",
        type: "ai-content-generate",
        label: "AI 内容生成",
        config: {
          system_prompt:
            "You are a site-builder content generator. Output ONLY one valid JSON object — no markdown fences, no commentary.",
          user_prompt_template: [
            "Design a cross-border B2B page for the brief below. Output ONLY a JSON object that is the request body for a page-build API, with exactly this shape:",
            '{"site":"<site>","slug":"<lowercase-kebab-unique>","pageTemplateCode":"<HTML>","sections":[{"collection":"product","items":[{"name":"...","slug":"<unique-kebab>"}]}],"publish":false}',
            "",
            "site = {{site}}",
            "contentType = {{contentType}}",
            "brief = {{brief}}",
            "",
            "Rules:",
            "- slug: lowercase kebab, unique per site.",
            '- sections: only use collection "product" (the only allowed business collection).',
            "- pageTemplateCode: raw HTML using Liquid template syntax (double-brace placeholders and percent-brace loop tags) to render a product list — loop a list named \"products\", each item rendering its \"name\" field.",
            "- Keep copy in the language/market implied by the brief.",
          ].join("\n"),
        },
      },
      {
        id: "build",
        type: "webhook",
        label: "建页",
        config: {
          url: "http://site-strapi:1340/api/site-engine/content/build",
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "x-internal-secret": "{{env:SITE_INTERNAL_SECRET}}",
          },
          body_template: "{{ai_result}}",
          response_mapping: { documentId: "page_document_id" },
        },
      },
      {
        id: "writeback",
        type: "webhook",
        label: "回写 brief",
        config: {
          url: "http://site-strapi:1340/api/content-briefs/{{documentId}}",
          method: "PUT",
          headers: {
            "Content-Type": "application/json",
            Authorization: "Bearer {{env:SITE_CMS_TOKEN}}",
          },
          body_template: '{"data":{"status":"done","resultPage":"{{page_document_id}}"}}',
        },
      },
      { id: "end", type: "end", label: "结束" },
    ],
    edges: [
      { id: "e1", source: "start", target: "gen" },
      { id: "e2", source: "gen", target: "build" },
      { id: "e3", source: "build", target: "writeback" },
      { id: "e4", source: "writeback", target: "end" },
    ],
  };

  // Workflow 是 draftAndPublish：须 publish 才能被 webhook 触发匹配（published_at 非空）。
  try {
    if (existing) {
      // 已存在则 upsert：重跑 seed 同步最新节点/边定义（如补 label、改节点）
      await strapi.documents(uid).update({ documentId: existing.documentId, data: workflow, status: "published" });
      strapi.log.info("[pulse] updated content-brief workflow");
    } else {
      await strapi.documents(uid).create({ data: workflow, status: "published" });
      strapi.log.info("[pulse] seeded content-brief workflow");
    }
  } catch (e) {
    // 种子失败不阻断 Strapi 启动（bootstrap 阶段），仅记录告警
    strapi.log.warn(`[pulse] seed content-brief workflow failed: ${e instanceof Error ? e.message : String(e)}`);
  }
}
