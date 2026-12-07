import { factories } from "@strapi/strapi";

export default factories.createCoreController("api::workflow-instance.workflow-instance", ({ strapi }) => ({
  async find(ctx) {
    const { data, meta } = await super.find(ctx);
    return { data, meta };
  },

  async findOne(ctx) {
    const { id } = ctx.params;
    const entity = await strapi.documents("api::workflow-instance.workflow-instance").findOne({
      documentId: id,
      populate: ["workflow_id"],
    });
    return { data: entity };
  },

  async create(ctx) {
    const result = await super.create(ctx);
    return result;
  },

  async update(ctx) {
    const { id } = ctx.params;
    const { lock_version } = ctx.request.body.data;

    const existing = await strapi.documents("api::workflow-instance.workflow-instance").findOne({
      documentId: id,
    });

    if (existing && lock_version !== undefined && existing.lock_version !== lock_version) {
      return ctx.conflict("实例已被其他进程更新，请重试", {
        current_version: existing.lock_version ?? 0,
      });
    }

    if (existing) {
      ctx.request.body.data.lock_version = (existing.lock_version ?? 0) + 1;
    }

    return super.update(ctx);
  },
}));
