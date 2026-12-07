import React from "react";
import type { NodeExecution } from "../types";
import { STATUS_COLORS } from "../utils/executionStatus";

export interface ExecutionTimelineProps {
  executions: NodeExecution[];
}

function formatDuration(startedAt: string | null, completedAt: string | null): string {
  if (!startedAt || !completedAt) return "—";
  const ms = new Date(completedAt).getTime() - new Date(startedAt).getTime();
  if (ms < 1000) return `${ms}ms`;
  return `${(ms / 1000).toFixed(2)}s`;
}

function formatTime(iso: string | null): string {
  if (!iso) return "—";
  return new Date(iso).toLocaleTimeString("en-US", { hour12: false });
}

/**
 * Renders a node execution timeline (chronological list of node executions with
 * status, duration and a compact input/output preview).
 */
export function ExecutionTimeline({ executions }: ExecutionTimelineProps) {
  if (executions.length === 0) {
    return <div style={{ color: "#666", padding: 12, fontSize: 13 }}>No executions yet.</div>;
  }

  const sorted = [...executions].sort((a, b) =>
    (a.startedAt ?? "").localeCompare(b.startedAt ?? "")
  );

  return (
    <div style={{ fontFamily: "system-ui, sans-serif" }}>
      {sorted.map((e, i) => {
        const color = STATUS_COLORS[e.status] ?? "#9e9e9e";
        return (
          <div
            key={e.documentId || `${e.nodeId}-${i}`}
            style={{
              display: "flex",
              alignItems: "flex-start",
              gap: 10,
              padding: "8px 0",
              borderBottom: i < sorted.length - 1 ? "1px solid #eee" : "none",
              fontSize: 13,
            }}
          >
            <span
              style={{
                flexShrink: 0,
                width: 10,
                height: 10,
                borderRadius: "50%",
                background: color,
                marginTop: 3,
              }}
            />
            <div style={{ flex: 1, minWidth: 0 }}>
              <div style={{ fontWeight: 600 }}>
                {e.nodeId}
                <span style={{ color: "#999", fontWeight: 400, marginLeft: 6 }}>
                  {e.nodeType}
                </span>
              </div>
              <div style={{ color: "#999", fontSize: 12, marginTop: 2 }}>
                {formatTime(e.startedAt)} · {formatDuration(e.startedAt, e.completedAt)}
                {e.errorMessage ? (
                  <span style={{ color: "#f44336", marginLeft: 8 }}>⚠ {e.errorMessage}</span>
                ) : null}
              </div>
            </div>
            <span
              style={{
                flexShrink: 0,
                color,
                fontSize: 12,
                fontWeight: 600,
                textTransform: "uppercase",
              }}
            >
              {e.status}
            </span>
          </div>
        );
      })}
    </div>
  );
}
