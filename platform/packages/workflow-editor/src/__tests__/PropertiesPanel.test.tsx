import { describe, it, expect, vi } from "vitest";
import { render, fireEvent, screen } from "@testing-library/react";
import { PropertiesPanel } from "../components/PropertiesPanel";
import type { Node } from "reactflow";

const makeNode = (overrides: Partial<Node> = {}): Node => ({
  id: "node-1",
  type: "start",
  position: { x: 100, y: 100 },
  data: { label: "Start Node", config: { key: "value" } },
  ...overrides,
});

describe("PropertiesPanel", () => {
  it("shows placeholder when no node selected", () => {
    render(<PropertiesPanel selectedNode={null} />);
    expect(screen.getByText("Select a node to edit its properties")).toBeTruthy();
  });

  it("shows node properties when selected", () => {
    render(<PropertiesPanel selectedNode={makeNode()} />);
    expect(screen.getByDisplayValue("node-1")).toBeTruthy(); // ID field
    expect(screen.getByDisplayValue("Start Node")).toBeTruthy(); // Label field
    expect(screen.getByDisplayValue("start")).toBeTruthy(); // Type field
  });

  it("updates label on change", () => {
    render(<PropertiesPanel selectedNode={makeNode()} />);
    const labelInput = screen.getByDisplayValue("Start Node");
    fireEvent.change(labelInput, { target: { value: "New Label" } });
    expect(screen.getByDisplayValue("New Label")).toBeTruthy();
  });

  it("calls onUpdateNode when Apply is clicked", () => {
    const onUpdateNode = vi.fn();
    render(<PropertiesPanel selectedNode={makeNode()} onUpdateNode={onUpdateNode} />);

    const labelInput = screen.getByDisplayValue("Start Node");
    fireEvent.change(labelInput, { target: { value: "Updated" } });
    fireEvent.click(screen.getByText("Apply"));

    expect(onUpdateNode).toHaveBeenCalledWith("node-1", {
      label: "Updated",
      config: { key: "value" },
    });
  });

  it("ID field is readonly", () => {
    render(<PropertiesPanel selectedNode={makeNode()} />);
    const idInput = screen.getByDisplayValue("node-1") as HTMLInputElement;
    expect(idInput.readOnly).toBe(true);
  });
});
