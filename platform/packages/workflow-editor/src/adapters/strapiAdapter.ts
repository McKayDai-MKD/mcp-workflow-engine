import type { Node, Edge } from "reactflow";

export interface StrapiWorkflow {
  documentId: string;
  name: string;
  key: string;
  nodes: StrapiNode[];
  edges: StrapiEdge[];
  trigger_config: any;
}

interface StrapiNode {
  id: string;
  type: string;
  label: string;
  position: { x: number; y: number };
  config: Record<string, any>;
}

interface StrapiEdge {
  id: string;
  source: string;
  target: string;
  label?: string | null;
  condition?: string | null;
}

export function strapiToReactFlow(workflow: StrapiWorkflow): { nodes: Node[]; edges: Edge[] } {
  const nodes: Node[] = (workflow.nodes || []).map((n) => ({
    id: n.id,
    type: n.type,
    position: n.position || { x: 0, y: 0 },
    data: { label: n.label, config: n.config || {} },
  }));

  const edges: Edge[] = (workflow.edges || []).map((e) => ({
    id: e.id,
    source: e.source,
    target: e.target,
    label: e.label || undefined,
    type: "smoothstep",
  }));

  return { nodes, edges };
}

export function reactFlowToStrapi(nodes: Node[], edges: Edge[], existing?: Partial<StrapiWorkflow>): StrapiWorkflow {
  return {
    documentId: existing?.documentId || "",
    name: existing?.name || "",
    key: existing?.key || "",
    nodes: nodes.map((n) => ({
      id: n.id,
      type: n.type || "task",
      label: n.data?.label || n.id,
      position: n.position,
      config: n.data?.config || {},
    })),
    edges: edges.map((e) => ({
      id: e.id,
      source: e.source,
      target: e.target,
      label: e.label?.toString() || null,
      condition: null,
    })),
    trigger_config: existing?.trigger_config || {},
  };
}
