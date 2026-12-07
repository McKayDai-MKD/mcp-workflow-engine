import { factories } from "@strapi/strapi";

export default factories.createCoreService("api::event-definition.event-definition", ({ strapi }) => ({
  async findByEventType(eventType: string, source?: string) {
    const filters: Record<string, any> = { event_type: eventType, enabled: true };
    if (source) filters.source = source;
    return strapi.documents("api::event-definition.event-definition").findMany({ filters });
  },
}));
