import type { CSSProperties } from "react";
import type { NodeExecution, NodeExecutionStatus } from "../types";

/**
 * Build a map of nodeId -> latest execution status.
 * Nodes can be executed multiple times (retries); the latest execution wins.
 */
export function buildExecutionStatusMap(
  executions: NodeExecution[]
): Record<string, NodeExecutionStatus> {
  const sorted = [...executions].sort((a, b) =>
    (a.startedAt ?? "").localeCompare(b.startedAt ?? "")
  );
  const map: Record<string, NodeExecutionStatus> = {};
  for (const e of sorted) {
    map[e.nodeId] = e.status;
  }
  return map;
}

const STATUS_STYLES: Record<string, CSSProperties> = {
  completed: { borderColor: "#4caf50", boxShadow: "0 0 0 2px #4caf50" },
  running: { borderColor: "#2196f3", boxShadow: "0 0 0 2px #2196f3" },
  failed: { borderColor: "#f44336", boxShadow: "0 0 0 2px #f44336" },
  pending: { borderColor: "#9e9e9e", boxShadow: "0 0 0 1px #9e9e9e" },
};

/** Return a style fragment used to highlight a node by its execution status. */
export function nodeStatusStyle(status?: string): CSSProperties {
  return STATUS_STYLES[status ?? ""] ?? {};
}

export const STATUS_COLORS: Record<string, string> = {
  completed: "#4caf50",
  running: "#2196f3",
  failed: "#f44336",
  pending: "#9e9e9e",
  suspended: "#ff9800",
};
