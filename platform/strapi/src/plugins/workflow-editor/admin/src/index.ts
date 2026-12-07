import { PLUGIN_ID } from "./pluginId";
import { PluginIcon } from "./components/PluginIcon";
import { ApprovalPanel } from "./components/ApprovalPanel";

export default {
  register(app: any) {
    app.registerPlugin({
      id: PLUGIN_ID,
      name: "Workflow Editor",
      isReady: true,
    });

    app.addMenuLink({
      to: `plugins/${PLUGIN_ID}`,
      icon: PluginIcon,
      intlLabel: {
        id: `${PLUGIN_ID}.plugin.name`,
        defaultMessage: "Workflow Editor",
      },
      Component: () => import("./pages/App"),
      permissions: [],
    });

    // 注入 content-manager 编辑页侧边栏：对常规 collection 的内容条目提供 发起/审批 按钮
    const contentManager = app.getPlugin("content-manager");
    const apis = contentManager?.apis;
    if (apis && "addEditViewSidePanel" in apis && typeof apis.addEditViewSidePanel === "function") {
      apis.addEditViewSidePanel([ApprovalPanel]);
    }
  },
};
