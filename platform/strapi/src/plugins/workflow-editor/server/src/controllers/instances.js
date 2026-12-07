'use strict';

const { publishResume, publishTrigger } = require('../utils/rabbitmq');

/**
 * Read-only endpoints exposing engine-written data (workflow instances + node executions)
 * that the Strapi content API cannot filter on, because the engine writes directly to Postgres:
 *   - instance -> workflow  is stored as context->>'workflow_document_id' (JSONB)
 *   - execution -> instance is stored in the node_executions_instance_id_lnk link table
 */

// The raw knex driver returns jsonb columns as JSON strings; parse them back to values.
function parseJson(v) {
  if (v === null || v === undefined) return v;
  if (typeof v === 'string') {
    try {
      return JSON.parse(v);
    } catch {
      return v;
    }
  }
  return v;
}

// knex 原始行 -> 前端 InstanceSummary 结构（与 listForWorkflow / instancesByEntity 共用）
function mapInstanceRow(r) {
  return {
    documentId: r.document_id,
    status: r.execution_status,
    currentNodeIds: parseJson(r.current_node_ids) ?? [],
    context: parseJson(r.context) ?? {},
    ownerId: r.owner_id,
    startedAt: r.started_at,
    completedAt: r.completed_at,
    lastHeartbeat: r.last_heartbeat,
    retryCount: r.retry_count,
    errorLog: parseJson(r.error_log) ?? [],
  };
}

module.exports = {
  async listForWorkflow(ctx) {
    const { documentId } = ctx.params;

    const rows = await strapi.db.connection('workflow_instances')
      .whereRaw("context->>'workflow_document_id' = ?", [documentId])
      .orderBy([
        { column: 'started_at', order: 'asc', nulls: 'last' },
        { column: 'created_at', order: 'asc' },
      ])
      .select(
        'document_id',
        'execution_status',
        'current_node_ids',
        'context',
        'owner_id',
        'started_at',
        'completed_at',
        'last_heartbeat',
        'retry_count',
        'error_log'
      );

    const data = rows.map(mapInstanceRow);

    return { data };
  },

  async executions(ctx) {
    const { documentId } = ctx.params;

    const rows = await strapi.db.connection('node_executions as ne')
      .join('node_executions_instance_id_lnk as lnk', 'lnk.node_execution_id', 'ne.id')
      .join('workflow_instances as wi', 'wi.id', 'lnk.workflow_instance_id')
      .where('wi.document_id', documentId)
      .orderBy('ne.started_at', 'asc')
      .select(
        'ne.document_id',
        'ne.node_id',
        'ne.node_type',
        'ne.status',
        'ne.input',
        'ne.output',
        'ne.error_message',
        'ne.started_at',
        'ne.completed_at'
      );

    const data = rows.map((r) => ({
      documentId: r.document_id,
      nodeId: r.node_id,
      nodeType: r.node_type,
      status: r.status,
      input: parseJson(r.input) ?? {},
      output: parseJson(r.output) ?? {},
      errorMessage: r.error_message,
      startedAt: r.started_at,
      completedAt: r.completed_at,
    }));

    return { data };
  },

  async resume(ctx) {
    const { documentId } = ctx.params;
    const { action, note } = ctx.request.body || {};
    if (!action) {
      return ctx.badRequest('action is required');
    }

    const input = { action };
    if (note) input.note = note;
    await publishResume(documentId, input);
    return { resumed: true, instanceId: documentId };
  },

  async cancel(ctx) {
    const { documentId } = ctx.params;
    await strapi.db.connection('workflow_instances')
      .where('document_id', documentId)
      .update({ execution_status: 'cancelled', completed_at: strapi.db.connection.fn.now() });
    return { cancelled: true, instanceId: documentId };
  },

  async createInstance(ctx) {
    const { workflowId, workflowVersion, context } = ctx.request.body || {};
    // 用 Document Service API 创建实例（relation 用 longhand documentId，绕开 content-api 的 relation bug）
    const created = await strapi.documents("api::workflow-instance.workflow-instance").create({
      data: {
        workflow_id: workflowId ? [{ documentId: workflowId }] : null,
        workflow_version: workflowVersion || 1,
        context: context || {},
      },
    });
    return { documentId: created.documentId, status: "created" };
  },

  async createExecution(ctx) {
    const { documentId } = ctx.params;
    const { nodeId, nodeType, status, input, output, errorMessage } = ctx.request.body || {};
    const created = await strapi.documents("api::node-execution.node-execution").create({
      data: {
        instance_id: [{ documentId }],
        node_id: nodeId,
        node_type: nodeType,
        status: status || "completed",
        input: input || {},
        output: output || {},
        error_message: errorMessage || null,
      },
    });
    return { documentId: created.documentId };
  },

  // 反查：某条具体内容（contentType + documentId）当前挂起/运行中的实例
  // 供 content-manager 编辑页注入的审批面板使用。
  async instancesByEntity(ctx) {
    const { contentType, documentId } = ctx.query || {};
    if (!contentType || !documentId) {
      return ctx.badRequest('contentType and documentId are required');
    }

    const rows = await strapi.db.connection('workflow_instances')
      .whereRaw("context->>'target_content_type' = ?", [contentType])
      .whereRaw("context->>'target_entity_id' = ?", [documentId])
      .whereIn('execution_status', ['suspended', 'running'])
      .orderBy([{ column: 'created_at', order: 'desc' }])
      .select(
        'document_id',
        'execution_status',
        'current_node_ids',
        'context',
        'owner_id',
        'started_at',
        'completed_at',
        'last_heartbeat',
        'retry_count',
        'error_log'
      );

    return { data: rows.map(mapInstanceRow) };
  },

  // 手动发起：从某条内容触发绑定到该 content_type 的工作流（event='content.submit'）
  async trigger(ctx) {
    const { contentType, documentId } = ctx.request.body || {};
    if (!contentType || !documentId) {
      return ctx.badRequest('contentType and documentId are required');
    }

    let entity;
    try {
      entity = await strapi.documents(contentType).findOne({ documentId });
    } catch (e) {
      return ctx.badRequest(`Failed to load entity: ${e.message}`);
    }
    if (!entity) {
      return ctx.notFound(`Entity not found: ${contentType}/${documentId}`);
    }

    await publishTrigger(contentType, entity);
    return { triggered: true, contentType, documentId };
  },
};
