import { describe, it, expect, vi } from "vitest";
import { render, fireEvent, screen } from "@testing-library/react";
import { NodePanel } from "../components/NodePanel";

describe("NodePanel", () => {
  it("renders all categories", () => {
    render(<NodePanel />);
    expect(screen.getByText("Flow")).toBeTruthy();
    expect(screen.getByText("Content")).toBeTruthy();
    expect(screen.getByText("AI")).toBeTruthy();
    expect(screen.getByText("Human")).toBeTruthy();
    expect(screen.getByText("Integration")).toBeTruthy();
    expect(screen.getByText("Schedule")).toBeTruthy();
  });

  it("renders draggable nodes", () => {
    render(<NodePanel />);
    const startNode = screen.getByText("Start");
    expect(startNode).toBeTruthy();
    expect(startNode.closest("[draggable]")).toBeTruthy();
  });

  it("calls onAddNode when a node is clicked", () => {
    const onAddNode = vi.fn();
    render(<NodePanel onAddNode={onAddNode} />);

    fireEvent.click(screen.getByText("Start"));
    expect(onAddNode).toHaveBeenCalledWith("start", "Start");
  });

  it("sets drag data on drag start", () => {
    render(<NodePanel />);
    const startNode = screen.getByText("Start");
    const dragEl = startNode.closest("[draggable]")!;

    const dataTransfer: any = {
      data: {} as Record<string, string>,
      effectAllowed: "",
      setData(format: string, data: string) {
        this.data[format] = data;
      },
      getData(format: string) {
        return this.data[format] || "";
      },
    };
    fireEvent.dragStart(dragEl, { dataTransfer });

    expect(dataTransfer.effectAllowed).toBe("move");
    expect(dataTransfer.data["application/reactflow-type"]).toBe("start");
    expect(dataTransfer.data["application/reactflow-label"]).toBe("Start");
  });

  it("renders all 18 node types", () => {
    render(<NodePanel />);
    const nodes = screen.getAllByText(/^(Start|End|Condition|Parallel|Join|Sub Workflow|Content Ops|Transform|AI Task|AI Classify|AI Translate|AI Generate|Approval|Notify|MCP Tool|Webhook|Timer|Wait Event)$/);
    expect(nodes).toHaveLength(18);
  });
});
