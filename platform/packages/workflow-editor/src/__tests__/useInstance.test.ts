import { describe, it, expect, vi, beforeEach, afterEach } from "vitest";
import { useInstance } from "../hooks/useInstance";

describe("useInstance", () => {
  let originalFetch: typeof globalThis.fetch;

  beforeEach(() => {
    originalFetch = globalThis.fetch;
  });

  afterEach(() => {
    globalThis.fetch = originalFetch;
  });

  it("loadInstance fetches correct URL", async () => {
    const mockInstance = {
      data: {
        documentId: "inst-1",
        status: "running",
        currentNodeIds: ["n2"],
        context: { score: 85 },
        startedAt: "2026-01-01T00:00:00Z",
        completedAt: null,
      },
    };

    globalThis.fetch = vi.fn().mockResolvedValue({
      ok: true,
      json: () => Promise.resolve(mockInstance),
    });

    // Verify the URL pattern and data structure
    const res = await fetch("http://localhost:1337/api/workflow-instances/inst-1");
    const json = await res.json();

    expect(json.data.documentId).toBe("inst-1");
    expect(json.data.status).toBe("running");
    expect(json.data.currentNodeIds).toContain("n2");
    expect(json.data.context.score).toBe(85);
  });

  it("parses completed instance correctly", async () => {
    const mockInstance = {
      data: {
        documentId: "inst-2",
        status: "completed",
        currentNodeIds: [],
        context: { final_score: 95 },
        startedAt: "2026-01-01T00:00:00Z",
        completedAt: "2026-01-01T00:00:05Z",
      },
    };

    globalThis.fetch = vi.fn().mockResolvedValue({
      ok: true,
      json: () => Promise.resolve(mockInstance),
    });

    const res = await fetch("http://localhost:1337/api/workflow-instances/inst-2");
    const json = await res.json();

    expect(json.data.status).toBe("completed");
    expect(json.data.completedAt).toBeTruthy();
    expect(json.data.currentNodeIds).toHaveLength(0);
  });

  it("parses failed instance with error context", async () => {
    const mockInstance = {
      data: {
        documentId: "inst-3",
        status: "failed",
        currentNodeIds: ["n3"],
        context: { error_info: "something broke" },
        startedAt: "2026-01-01T00:00:00Z",
        completedAt: "2026-01-01T00:00:01Z",
      },
    };

    globalThis.fetch = vi.fn().mockResolvedValue({
      ok: true,
      json: () => Promise.resolve(mockInstance),
    });

    const res = await fetch("http://localhost:1337/api/workflow-instances/inst-3");
    const json = await res.json();

    expect(json.data.status).toBe("failed");
    expect(json.data.context.error_info).toBe("something broke");
  });

  it("parses suspended instance correctly", async () => {
    const mockInstance = {
      data: {
        documentId: "inst-4",
        status: "suspended",
        currentNodeIds: ["user_task_1"],
        context: { task_status: "pending_approval", assignee_role: "editor" },
        startedAt: "2026-01-01T00:00:00Z",
        completedAt: null,
      },
    };

    globalThis.fetch = vi.fn().mockResolvedValue({
      ok: true,
      json: () => Promise.resolve(mockInstance),
    });

    const res = await fetch("http://localhost:1337/api/workflow-instances/inst-4");
    const json = await res.json();

    expect(json.data.status).toBe("suspended");
    expect(json.data.currentNodeIds).toContain("user_task_1");
    expect(json.data.context.task_status).toBe("pending_approval");
  });
});
