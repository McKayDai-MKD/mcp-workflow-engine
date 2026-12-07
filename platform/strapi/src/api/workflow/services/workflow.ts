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
      filters: filters as any,
      populate: ["*"] as any,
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
        version: ((existing as any).version || 1) + 1,
      } as any,
    });
  },
}));
