export default {
  routes: [
    { method: "GET", path: "/node-types", handler: "node-type.find", config: { policies: [], auth: false } },
    { method: "GET", path: "/node-types/:id", handler: "node-type.findOne", config: { policies: [], auth: false } },
    { method: "POST", path: "/node-types", handler: "node-type.create", config: { policies: [], auth: false } },
    { method: "PUT", path: "/node-types/:id", handler: "node-type.update", config: { policies: [], auth: false } },
    { method: "DELETE", path: "/node-types/:id", handler: "node-type.delete", config: { policies: [], auth: false } },
  ],
};
