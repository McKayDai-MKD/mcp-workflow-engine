import { describe, it, expect } from "vitest";
import { buildExecutionStatusMap, nodeStatusStyle } from "../utils/executionStatus";
import type { NodeExecution } from "../types";

const exec = (nodeId: string, status: NodeExecution["status"], startedAt: string): NodeExecution => ({
  documentId: `${nodeId}-${status}`,
  nodeId,
  nodeType: "task",
  status,
  input: {},
  output: {},
  startedAt,
  completedAt: startedAt,
});

describe("buildExecutionStatusMap", () => {
  it("maps each node to its latest execution status", () => {
    const executions = [
      exec("n1", "running", "2026-01-01T00:00:01Z"),
      exec("n1", "completed", "2026-01-01T00:00:02Z"), // latest wins
      exec("n2", "failed", "2026-01-01T00:00:03Z"),
    ];
    const map = buildExecutionStatusMap(executions);
    expect(map["n1"]).toBe("completed");
    expect(map["n2"]).toBe("failed");
  });

  it("returns empty map for no executions", () => {
    expect(buildExecutionStatusMap([])).toEqual({});
  });
});

describe("nodeStatusStyle", () => {
  it("returns a style for known statuses and empty for unknown", () => {
    expect(nodeStatusStyle("completed").borderColor).toBe("#4caf50");
    expect(nodeStatusStyle("failed").borderColor).toBe("#f44336");
    expect(nodeStatusStyle(undefined)).toEqual({});
    expect(nodeStatusStyle("nonsense")).toEqual({});
  });
});
