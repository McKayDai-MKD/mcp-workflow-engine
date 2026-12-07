import { factories } from "@strapi/strapi";

export default factories.createCoreController("api::mcp-server-registry.mcp-server-registry", ({ strapi }) => ({
  async find(ctx) {
    const { data, meta } = await super.find(ctx);
    return { data, meta };
  },
}));
