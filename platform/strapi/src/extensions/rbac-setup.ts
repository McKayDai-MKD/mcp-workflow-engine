export async function setupRBAC({ strapi }: { strapi: any }) {
  console.log("[pulse] Setting up RBAC roles...");

  const roleService = strapi.admin.services.role;
  if (!roleService) {
    console.warn("[pulse] Admin role service not available, skipping RBAC setup");
    return;
  }

  const existingRoles = await roleService.find();
  const roleNames = existingRoles.map((r: any) => r.name);

  if (!roleNames.includes("Workflow Designer")) {
    await roleService.create({
      name: "Workflow Designer",
      description: "可创建、编辑、删除工作流定义，查看所有实例",
    });
    console.log("[pulse] Created role: Workflow Designer");
  }

  if (!roleNames.includes("Workflow Viewer")) {
    await roleService.create({
      name: "Workflow Viewer",
      description: "只读工作流定义和实例",
    });
    console.log("[pulse] Created role: Workflow Viewer");
  }

  console.log("[pulse] RBAC setup complete");
}
