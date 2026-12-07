import { factories } from "@strapi/strapi";

export default factories.createCoreService("api::workflow-instance.workflow-instance", ({ strapi }) => ({
  async findByStatus(status: string | string[], limit = 100) {
    const statuses = Array.isArray(status) ? status : [status];
    return strapi.documents("api::workflow-instance.workflow-instance").findMany({
      filters: { status: { $in: statuses } } as any,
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
      data: { last_heartbeat: new Date().toISOString() } as any,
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
      data: data as any,
    });
  },

  async appendError(documentId: string, error: Record<string, any>) {
    const instance = await strapi.documents("api::workflow-instance.workflow-instance").findOne({
      documentId,
    });
    const existingLog: any[] = (instance as any)?.error_log || [];
    const errorLog = [...existingLog, { ...error, timestamp: new Date().toISOString() }];
    return strapi.documents("api::workflow-instance.workflow-instance").update({
      documentId,
      data: { error_log: errorLog } as any,
    });
  },
}));
