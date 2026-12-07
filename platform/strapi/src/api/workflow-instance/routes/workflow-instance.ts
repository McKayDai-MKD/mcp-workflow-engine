export default {
  routes: [
    {
      method: "GET",
      path: "/workflow-instances",
      handler: "workflow-instance.find",
      config: { policies: [], auth: false },
    },
    {
      method: "GET",
      path: "/workflow-instances/:id",
      handler: "workflow-instance.findOne",
      config: { policies: [], auth: false },
    },
    {
      method: "POST",
      path: "/workflow-instances",
      handler: "workflow-instance.create",
      config: { policies: [], auth: false },
    },
    {
      method: "PUT",
      path: "/workflow-instances/:id",
      handler: "workflow-instance.update",
      config: { policies: [], auth: false },
    },
    {
      method: "DELETE",
      path: "/workflow-instances/:id",
      handler: "workflow-instance.delete",
      config: { policies: [], auth: false },
    },
  ],
};
