import React from "react";
import type { InstanceSummary } from "../types";
import { computeStats } from "../utils/stats";
import { STATUS_COLORS } from "../utils/executionStatus";

export interface WorkflowStatsProps {
  instances: InstanceSummary[];
}

function formatMs(ms: number): string {
  if (ms < 1000) return `${ms}ms`;
  if (ms < 60000) return `${(ms / 1000).toFixed(1)}s`;
  return `${(ms / 60000).toFixed(1)}m`;
}

/**
 * Renders aggregate statistics for a set of workflow instances:
 * total, success rate, average duration, P50 and P95 latency.
 */
export function WorkflowStats({ instances }: WorkflowStatsProps) {
  const stats = computeStats(instances);

  const cells: { label: string; value: string }[] = [
    { label: "Total runs", value: String(stats.total) },
    { label: "Success rate", value: `${stats.successRate.toFixed(1)}%` },
    { label: "Avg duration", value: formatMs(stats.avgDurationMs) },
    { label: "P50", value: formatMs(stats.p50Ms) },
    { label: "P95", value: formatMs(stats.p95Ms) },
  ];

  return (
    <div style={{ fontFamily: "system-ui, sans-serif" }}>
      <div style={{ display: "flex", gap: 16, flexWrap: "wrap" }}>
        {cells.map((c) => (
          <div
            key={c.label}
            style={{
              flex: "1 1 80px",
              minWidth: 80,
              background: "#fafafa",
              border: "1px solid #eee",
              borderRadius: 6,
              padding: "10px 12px",
            }}
          >
            <div style={{ fontSize: 12, color: "#999" }}>{c.label}</div>
            <div style={{ fontSize: 18, fontWeight: 700, marginTop: 2 }}>{c.value}</div>
          </div>
        ))}
      </div>

      <div style={{ display: "flex", gap: 12, marginTop: 12, flexWrap: "wrap" }}>
        {Object.entries(stats.byStatus).map(([status, count]) => (
          <span
            key={status}
            style={{
              fontSize: 12,
              padding: "2px 8px",
              borderRadius: 999,
              background: STATUS_COLORS[status] ?? "#eee",
              color: "#fff",
            }}
          >
            {status}: {count}
          </span>
        ))}
      </div>
    </div>
  );
}
