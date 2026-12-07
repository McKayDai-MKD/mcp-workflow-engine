export { StartNode } from "./StartNode";
export { EndNode } from "./EndNode";
export { TaskNode } from "./TaskNode";
export { ConditionNode } from "./ConditionNode";
export { AINode } from "./AINode";
export { UserTaskNode } from "./UserTaskNode";

import type { NodeTypes } from "reactflow";
import { StartNode } from "./StartNode";
import { EndNode } from "./EndNode";
import { TaskNode } from "./TaskNode";
import { ConditionNode } from "./ConditionNode";
import { AINode } from "./AINode";
import { UserTaskNode } from "./UserTaskNode";

export const nodeTypes: NodeTypes = {
  start: StartNode,
  end: EndNode,
  task: TaskNode,
  condition: ConditionNode,
  "strapi-entity": TaskNode,
  "content-transform": TaskNode,
  "ai-task": AINode,
  "ai-classify": AINode,
  "ai-translate": AINode,
  "ai-content-generate": AINode,
  "user-task": UserTaskNode,
  notification: TaskNode,
  "mcp-tool": TaskNode,
  webhook: TaskNode,
  timer: TaskNode,
  "wait-event": UserTaskNode,
  parallel: TaskNode,
  join: TaskNode,
  "sub-workflow": TaskNode,
};
