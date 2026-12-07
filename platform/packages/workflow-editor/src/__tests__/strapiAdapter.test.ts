import { describe, it, expect } from "vitest";
import { strapiToReactFlow, reactFlowToStrapi } from "../adapters/strapiAdapter";

describe("strapiAdapter", () => {
  const strapiWorkflow = {
    documentId: "wf-1",
    name: "Test Workflow",
    key: "test-flow",
    nodes: [
      { id: "n1", type: "start", label: "Start", position: { x: 100, y: 100 }, config: {} },
      { id: "n2", type: "end", label: "End", position: { x: 300, y: 100 }, config: {} },
    ],
    edges: [
      { id: "e1", source: "n1", target: "n2", label: null, condition: null },
    ],
    trigger_config: { type: "webhook", event: "test.event" },
  };

  it("strapiToReactFlow converts nodes correctly", () => {
    const { nodes, edges } = strapiToReactFlow(strapiWorkflow);
    expect(nodes).toHaveLength(2);
    expect(nodes[0].id).toBe("n1");
    expect(nodes[0].type).toBe("start");
    expect(nodes[0].position).toEqual({ x: 100, y: 100 });
    expect(nodes[0].data.label).toBe("Start");
    expect(edges).toHaveLength(1);
    expect(edges[0].source).toBe("n1");
    expect(edges[0].target).toBe("n2");
  });

  it("reactFlowToStrapi converts back to Strapi format", () => {
    const { nodes, edges } = strapiToReactFlow(strapiWorkflow);
    const result = reactFlowToStrapi(nodes, edges, strapiWorkflow);

    expect(result.nodes).toHaveLength(2);
    expect(result.nodes[0].id).toBe("n1");
    expect(result.nodes[0].type).toBe("start");
    expect(result.edges).toHaveLength(1);
    expect(result.trigger_config).toEqual({ type: "webhook", event: "test.event" });
  });

  it("reactFlowToStrapi preserves existing fields", () => {
    const { nodes, edges } = strapiToReactFlow(strapiWorkflow);
    const result = reactFlowToStrapi(nodes, edges, { documentId: "wf-99", name: "Custom" });

    expect(result.documentId).toBe("wf-99");
    expect(result.name).toBe("Custom");
  });

  it("strapiToReactFlow handles empty nodes and edges", () => {
    const { nodes, edges } = strapiToReactFlow({
      documentId: "empty", name: "Empty", key: "empty",
      nodes: [], edges: [], trigger_config: {},
    });
    expect(nodes).toHaveLength(0);
    expect(edges).toHaveLength(0);
  });

  it("reactFlowToStrapi handles empty arrays", () => {
    const result = reactFlowToStrapi([], [], {});
    expect(result.nodes).toHaveLength(0);
    expect(result.edges).toHaveLength(0);
  });
});
