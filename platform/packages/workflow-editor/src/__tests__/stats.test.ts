import { describe, it, expect } from "vitest";
import { computeStats } from "../utils/stats";
import type { InstanceSummary } from "../types";

const inst = (status: string, startedAt: string | null, completedAt: string | null): InstanceSummary => ({
  documentId: Math.random().toString(36).slice(2),
  status,
  currentNodeIds: [],
  context: {},
  startedAt,
  completedAt,
});

describe("computeStats", () => {
  it("computes success rate and status counts", () => {
    const instances = [
      inst("completed", "2026-01-01T00:00:00Z", "2026-01-01T00:00:02Z"),
      inst("completed", "2026-01-01T00:00:00Z", "2026-01-01T00:00:03Z"),
      inst("failed", "2026-01-01T00:00:00Z", "2026-01-01T00:00:01Z"),
      inst("running", "2026-01-01T00:00:00Z", null),
    ];
    const s = computeStats(instances);
    expect(s.total).toBe(4);
    expect(s.byStatus["completed"]).toBe(2);
    expect(s.byStatus["failed"]).toBe(1);
    expect(s.byStatus["running"]).toBe(1);
    expect(s.successRate).toBeCloseTo(50, 1);
  });

  it("computes avg duration ignoring running instances", () => {
    const instances = [
      inst("completed", "2026-01-01T00:00:00Z", "2026-01-01T00:00:01Z"), // 1000ms
      inst("completed", "2026-01-01T00:00:00Z", "2026-01-01T00:00:02Z"), // 2000ms
      inst("completed", "2026-01-01T00:00:00Z", "2026-01-01T00:00:03Z"), // 3000ms
      inst("completed", "2026-01-01T00:00:00Z", "2026-01-01T00:00:04Z"), // 4000ms
      inst("running", "2026-01-01T00:00:00Z", null),
    ];
    const s = computeStats(instances);
    expect(s.avgDurationMs).toBe(2500);
    // nearest-rank percentiles over [1000,2000,3000,4000]
    expect(s.p50Ms).toBe(3000);
    expect(s.p95Ms).toBe(4000);
  });

  it("returns zeros for empty input", () => {
    const s = computeStats([]);
    expect(s.total).toBe(0);
    expect(s.successRate).toBe(0);
    expect(s.avgDurationMs).toBe(0);
    expect(s.p50Ms).toBe(0);
    expect(s.p95Ms).toBe(0);
  });
});
