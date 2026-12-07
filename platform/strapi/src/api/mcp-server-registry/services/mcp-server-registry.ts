import { factories } from "@strapi/strapi";

export default factories.createCoreService("api::mcp-server-registry.mcp-server-registry", ({ strapi }) => ({
  async findEnabled() {
    return strapi.documents("api::mcp-server-registry.mcp-server-registry").findMany({
      filters: { enabled: true },
    });
  },

  async findByName(name: string) {
    const results = await strapi.documents("api::mcp-server-registry.mcp-server-registry").findMany({
      filters: { name, enabled: true },
      limit: 1,
    });
    return results.length > 0 ? results[0] : null;
  },
}));
