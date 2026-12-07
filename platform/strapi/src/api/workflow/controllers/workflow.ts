import { factories } from "@strapi/strapi";

export default factories.createCoreController("api::workflow.workflow", ({ strapi }) => ({
  async find(ctx) {
    const { data, meta } = await super.find(ctx);
    return { data, meta };
  },

  async findOne(ctx) {
    const { id } = ctx.params;
    const entity = await strapi.documents("api::workflow.workflow").findOne({
      documentId: id,
    });
    return { data: entity };
  },

  async create(ctx) {
    const result = await super.create(ctx);
    return result;
  },

  async update(ctx) {
    const { id } = ctx.params;
    const existing = await strapi.documents("api::workflow.workflow").findOne({
      documentId: id,
    });

    if (existing && existing.publishedAt) {
      const newVersion = (existing.version || 1) + 1;
      ctx.request.body.data = {
        ...ctx.request.body.data,
        version: newVersion,
      };
    }

    const result = await super.update(ctx);
    return result;
  },
}));
