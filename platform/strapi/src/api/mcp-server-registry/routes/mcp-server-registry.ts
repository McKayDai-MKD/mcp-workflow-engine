export default {
  routes: [
    { method: "GET", path: "/mcp-server-registries", handler: "mcp-server-registry.find", config: { policies: [], auth: false } },
    { method: "GET", path: "/mcp-server-registries/:id", handler: "mcp-server-registry.findOne", config: { policies: [], auth: false } },
    { method: "POST", path: "/mcp-server-registries", handler: "mcp-server-registry.create", config: { policies: [], auth: false } },
    { method: "PUT", path: "/mcp-server-registries/:id", handler: "mcp-server-registry.update", config: { policies: [], auth: false } },
    { method: "DELETE", path: "/mcp-server-registries/:id", handler: "mcp-server-registry.delete", config: { policies: [], auth: false } },
  ],
};
