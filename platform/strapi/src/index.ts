// import type { Core } from '@strapi/strapi';
import lifecycleHooks from "./extensions/lifecycle-hooks";
import { setupRBAC } from "./extensions/rbac-setup";
import { seedNodeTypes } from "./extensions/seed-node-types";
import { seedContentBriefWorkflow } from "./extensions/seed-content-brief-workflow";

export default {
  /**
   * An asynchronous register function that runs before
   * your application is initialized.
   *
   * This gives you an opportunity to extend code.
   */
  register(/* { strapi }: { strapi: Core.Strapi } */) {},

  /**
   * An asynchronous bootstrap function that runs before
   * your application gets started.
   *
   * This gives you an opportunity to set up your data model,
   * run jobs, or perform some special logic.
   */
  async bootstrap({ strapi }: { strapi: any }) {
    await lifecycleHooks.bootstrap({ strapi });
    await setupRBAC({ strapi });
    await seedNodeTypes({ strapi });
    await seedContentBriefWorkflow({ strapi });
  },
};
