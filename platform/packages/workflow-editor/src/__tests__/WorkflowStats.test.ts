import { describe, it, expect } from "vitest";

describe("WorkflowStats", () => {
  const instances = [
    { status: "completed", duration: 2500 },
    { status: "completed", duration: 3000 },
    { status: "completed", duration: 2800 },
    { status: "completed", duration: 3500 },
    { status: "completed", duration: 2200 },
    { status: "failed", duration: 100 },
    { status: "failed", duration: 200 },
    { status: "completed", duration: 3200 },
    { status: "completed", duration: 2900 },
    { status: "completed", duration: 5000 },
    { status: "completed", duration: 2600 },
    { status: "completed", duration: 3100 },
  ];

  it("calculates success rate", () => {
    const total = instances.length;
    const succeeded = instances.filter(i => i.status === "completed").length;
    const rate = (succeeded / total) * 100;
    expect(rate).toBeCloseTo(83.33, 1); // 10/12 = 83.33%
  });

  it("calculates average duration", () => {
    const completed = instances.filter(i => i.status === "completed").map(i => i.duration);
    const avg = completed.reduce((sum, d) => sum + d, 0) / completed.length;
    expect(avg).toBeGreaterThan(2000);
    expect(avg).toBeLessThan(4000);
  });

  it("calculates P50 and P95", () => {
    const completed = instances.filter(i => i.status === "completed").map(i => i.duration).sort((a, b) => a - b);

    const p50 = completed[Math.floor(completed.length * 0.5)];
    const p95 = completed[Math.floor(completed.length * 0.95)];

    expect(p50).toBeGreaterThan(2500);
    expect(p95).toBeGreaterThan(p50);
  });

  it("counts by status correctly", () => {
    const counts: Record<string, number> = {};
    for (const inst of instances) {
      counts[inst.status] = (counts[inst.status] || 0) + 1;
    }
    expect(counts["completed"]).toBe(10);
    expect(counts["failed"]).toBe(2);
    expect(counts["suspended"]).toBeUndefined();
  });
});
