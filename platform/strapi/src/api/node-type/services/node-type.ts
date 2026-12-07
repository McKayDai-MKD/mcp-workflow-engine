import { factories } from "@strapi/strapi";

export default factories.createCoreService("api::node-type.node-type", ({ strapi }) => ({
  async findByCategory(category: string) {
    return strapi.documents("api::node-type.node-type").findMany({
      filters: { category, enabled: true } as any,
    });
  },

  async findAllEnabled() {
    return strapi.documents("api::node-type.node-type").findMany({
      filters: { enabled: true },
    });
  },
}));
