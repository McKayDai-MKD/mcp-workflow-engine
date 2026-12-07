import { describe, it, expect } from "vitest";

// Standalone data transformation test (no React rendering needed)
// The timeline component would take node_executions and render them
describe("ExecutionTimeline data logic", () => {
  const mockExecutions = [
    { node_id: "start", node_type: "start", status: "completed", started_at: "2026-01-01T00:00:00.000Z", completed_at: "2026-01-01T00:00:00.001Z", input: {}, output: {} },
    { node_id: "ai_review", node_type: "ai-task", status: "completed", started_at: "2026-01-01T00:00:00.010Z", completed_at: "2026-01-01T00:00:02.310Z", input: { body: "test" }, output: { approved: true } },
    { node_id: "condition", node_type: "condition", status: "completed", started_at: "2026-01-01T00:00:02.310Z", completed_at: "2026-01-01T00:00:02.311Z", input: { approved: true }, output: { result: true } },
    { node_id: "publish", node_type: "strapi-entity", status: "completed", started_at: "2026-01-01T00:00:02.320Z", completed_at: "2026-01-01T00:00:02.820Z", input: { article_id: 1 }, output: { status: "published" } },
    { node_id: "end", node_type: "end", status: "completed", started_at: "2026-01-01T00:00:02.820Z", completed_at: "2026-01-01T00:00:02.821Z", input: {}, output: {} },
  ];

  it("timeline has correct execution order", () => {
    const sorted = [...mockExecutions].sort(
      (a, b) => new Date(a.started_at).getTime() - new Date(b.started_at).getTime()
    );
    expect(sorted[0].node_id).toBe("start");
    expect(sorted[1].node_id).toBe("ai_review");
    expect(sorted[2].node_id).toBe("condition");
    expect(sorted[3].node_id).toBe("publish");
    expect(sorted[4].node_id).toBe("end");
  });

  it("calculates duration for each node", () => {
    for (const exec of mockExecutions) {
      const duration = new Date(exec.completed_at!).getTime() - new Date(exec.started_at).getTime();
      expect(duration).toBeGreaterThanOrEqual(0);
    }

    const aiReview = mockExecutions[1];
    const aiDuration = new Date(aiReview.completed_at!).getTime() - new Date(aiReview.started_at).getTime();
    expect(aiDuration).toBe(2300); // 2.3 seconds in ms
  });

  it("identifies failed executions", () => {
    const failed = mockExecutions.filter(e => e.status === "failed");
    const completed = mockExecutions.filter(e => e.status === "completed");
    expect(failed).toHaveLength(0);
    expect(completed).toHaveLength(5);
  });

  it("total workflow duration is correct", () => {
    const start = new Date(mockExecutions[0].started_at).getTime();
    const end = new Date(mockExecutions[4].completed_at!).getTime();
    const totalDuration = end - start;
    expect(totalDuration).toBe(2821); // ~2.8s total
  });
});
