import type { InstanceSummary } from "../types";

export interface WorkflowStatsResult {
  total: number;
  byStatus: Record<string, number>;
  successRate: number; // percentage 0-100 of completed vs total
  avgDurationMs: number;
  p50Ms: number;
  p95Ms: number;
}

function durationMs(inst: InstanceSummary): number | null {
  if (!inst.startedAt || !inst.completedAt) return null;
  const d = new Date(inst.completedAt).getTime() - new Date(inst.startedAt).getTime();
  return Number.isFinite(d) && d >= 0 ? d : null;
}

export function computeStats(instances: InstanceSummary[]): WorkflowStatsResult {
  const byStatus: Record<string, number> = {};
  const durations: number[] = [];

  for (const inst of instances) {
    byStatus[inst.status] = (byStatus[inst.status] || 0) + 1;
    const d = durationMs(inst);
    if (d !== null) durations.push(d);
  }

  const total = instances.length;
  const successRate = total === 0 ? 0 : ((byStatus["completed"] || 0) / total) * 100;

  const sorted = [...durations].sort((a, b) => a - b);
  const pct = (p: number) =>
    sorted.length === 0 ? 0 : sorted[Math.min(sorted.length - 1, Math.floor(sorted.length * p))];

  const avgDurationMs =
    sorted.length === 0 ? 0 : sorted.reduce((s, d) => s + d, 0) / sorted.length;

  return {
    total,
    byStatus,
    successRate,
    avgDurationMs,
    p50Ms: pct(0.5),
    p95Ms: pct(0.95),
  };
}
