export default {
  routes: [
    {
      method: "GET",
      path: "/workflows",
      handler: "workflow.find",
      config: { policies: [], auth: false },
    },
    {
      method: "GET",
      path: "/workflows/:id",
      handler: "workflow.findOne",
      config: { policies: [], auth: false },
    },
    {
      method: "POST",
      path: "/workflows",
      handler: "workflow.create",
      config: { policies: [], auth: false },
    },
    {
      method: "PUT",
      path: "/workflows/:id",
      handler: "workflow.update",
      config: { policies: [], auth: false },
    },
    {
      method: "DELETE",
      path: "/workflows/:id",
      handler: "workflow.delete",
      config: { policies: [], auth: false },
    },
  ],
};
