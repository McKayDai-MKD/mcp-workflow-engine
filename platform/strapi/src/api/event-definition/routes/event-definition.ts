export default {
  routes: [
    { method: "GET", path: "/event-definitions", handler: "event-definition.find", config: { policies: [], auth: false } },
    { method: "GET", path: "/event-definitions/:id", handler: "event-definition.findOne", config: { policies: [], auth: false } },
    { method: "POST", path: "/event-definitions", handler: "event-definition.create", config: { policies: [], auth: false } },
    { method: "PUT", path: "/event-definitions/:id", handler: "event-definition.update", config: { policies: [], auth: false } },
    { method: "DELETE", path: "/event-definitions/:id", handler: "event-definition.delete", config: { policies: [], auth: false } },
  ],
};
