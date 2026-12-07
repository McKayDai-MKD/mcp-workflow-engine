import { describe, it, expect } from "vitest";
import { render, screen } from "@testing-library/react";
import { WorkflowEditor } from "../components/WorkflowEditor";

describe("WorkflowEditor", () => {
  it("renders without crashing", () => {
    const { container } = render(
      <WorkflowEditor apiBaseUrl="http://localhost:1337" />
    );
    expect(container.querySelector(".react-flow")).toBeTruthy();
  });

  it("renders save button in design mode", () => {
    render(<WorkflowEditor apiBaseUrl="http://localhost:1337" mode="design" />);
    expect(screen.getByText("Save Workflow")).toBeTruthy();
  });

  it("does not render save button in view mode", () => {
    render(<WorkflowEditor apiBaseUrl="http://localhost:1337" mode="view" />);
    const buttons = document.querySelectorAll("button");
    const saveBtn = Array.from(buttons).find(b => b.textContent?.includes("Save Workflow"));
    expect(saveBtn).toBeFalsy();
  });

  it("renders with initial nodes and edges", () => {
    render(
      <WorkflowEditor
        apiBaseUrl="http://localhost:1337"
        initialNodes={[{ id: "n1", type: "start", position: { x: 0, y: 0 }, data: { label: "S" } }]}
        initialEdges={[]}
      />
    );
    expect(document.querySelector(".react-flow__node")).toBeTruthy();
  });
});
