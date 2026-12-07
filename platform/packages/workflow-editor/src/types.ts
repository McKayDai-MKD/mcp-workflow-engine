export type NodeExecutionStatus = "pending" | "running" | "completed" | "failed";

export interface NodeExecution {
  documentId: string;
  nodeId: string;
  nodeType: string;
  status: NodeExecutionStatus;
  input: Record<string, any>;
  output: Record<string, any>;
  errorMessage?: string | null;
  startedAt: string | null;
  completedAt: string | null;
}

export interface InstanceSummary {
  documentId: string;
  status: string;
  currentNodeIds: string[];
  context: Record<string, any>;
  ownerId?: string | null;
  startedAt: string | null;
  completedAt: string | null;
  lastHeartbeat?: string | null;
  retryCount?: number;
  errorLog?: any[];
}
