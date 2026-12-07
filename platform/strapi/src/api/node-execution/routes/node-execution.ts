export default {
  routes: [
    { method: "GET", path: "/node-executions", handler: "node-execution.find", config: { policies: [], auth: false } },
    { method: "GET", path: "/node-executions/:id", handler: "node-execution.findOne", config: { policies: [], auth: false } },
    { method: "POST", path: "/node-executions", handler: "node-execution.create", config: { policies: [], auth: false } },
    { method: "PUT", path: "/node-executions/:id", handler: "node-execution.update", config: { policies: [], auth: false } },
    { method: "DELETE", path: "/node-executions/:id", handler: "node-execution.delete", config: { policies: [], auth: false } },
  ],
};
