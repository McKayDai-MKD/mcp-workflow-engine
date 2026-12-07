import { factories } from "@strapi/strapi";

export default factories.createCoreService("api::node-execution.node-execution", ({ strapi }) => ({
  async findByInstanceAndNode(instanceDocumentId: string, nodeId: string) {
    const instances = await strapi.documents("api::workflow-instance.workflow-instance").findMany({
      filters: { documentId: instanceDocumentId },
    });
    if (!instances.length) return null;

    const executions = await strapi.documents("api::node-execution.node-execution").findMany({
      filters: {
        instance_id: instances[0].id as any,
        node_id: nodeId,
        status: "completed",
      } as any,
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
      filters: { instance_id: instances[0].id as any } as any,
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
        error_message: errorMessage || undefined,
        started_at: now,
        completed_at: now,
      },
    });
  },
}));
