import React, { useCallback, useMemo, useState } from "react";
import {
  ReactFlow,
  ReactFlowProvider,
  Background,
  Controls,
  MiniMap,
  Connection,
  Edge,
  Node,
  addEdge,
  useNodesState,
  useEdgesState,
  BackgroundVariant,
} from "reactflow";
import "reactflow/dist/style.css";
import { STATUS_COLORS } from "../utils/executionStatus";
import { nodeTypes } from "./nodes";

export type EditorMode = "design" | "view" | "instance";

export interface WorkflowEditorProps {
  apiBaseUrl: string;
  authToken?: string;
  workflowId?: string;
  mode?: EditorMode;
  initialNodes?: Node[];
  initialEdges?: Edge[];
  onSave?: (nodes: Node[], edges: Edge[]) => void;
  onWorkflowChange?: (data: any) => void;
  readOnly?: boolean;
  /** nodeId -> execution status, used to highlight the executed path (instance mode). */
  executionStatusMap?: Record<string, string>;
  /** node ids that are currently executing / awaiting (user-task / wait-event). */
  currentNodeIds?: string[];
}

export function WorkflowEditor({
  apiBaseUrl,
  authToken,
  workflowId,
  mode = "design",
  initialNodes = [],
  initialEdges = [],
  onSave,
  onWorkflowChange,
  readOnly = false,
  executionStatusMap,
  currentNodeIds = [],
}: WorkflowEditorProps) {
  const [nodes, setNodes, onNodesChange] = useNodesState(initialNodes);
  const [edges, setEdges, onEdgesChange] = useEdgesState(initialEdges);

  const onConnect = useCallback(
    (connection: Connection) => {
      if (readOnly) return;
      setEdges((eds) => addEdge({ ...connection, type: "smoothstep" }, eds));
    },
    [readOnly, setEdges]
  );

  const handleSave = useCallback(() => {
    const data = {
      nodes: nodes.map((n) => ({
        id: n.id,
        type: n.type || "default",
        label: n.data?.label || n.id,
        position: n.position,
        config: n.data?.config || {},
      })),
      edges: edges.map((e) => ({
        id: e.id,
        source: e.source,
        target: e.target,
        label: e.label?.toString() || null,
        condition: e.data?.condition || null,
      })),
    };
    onSave?.(nodes, edges);
    onWorkflowChange?.(data);
  }, [nodes, edges, onSave, onWorkflowChange]);

  // Apply execution status to nodes (for instance mode / path highlight) and color
  // edges whose source node has completed.
  const displayNodes = useMemo<Node[]>(() => {
    if (!executionStatusMap) return nodes;
    return nodes.map((n) => {
      const status = executionStatusMap[n.id];
      const isCurrent = currentNodeIds.includes(n.id);
      return {
        ...n,
        data: {
          ...n.data,
          status: isCurrent && !status ? "running" : status,
        },
        className: isCurrent ? "pulse-node-current" : undefined,
      };
    });
  }, [nodes, executionStatusMap, currentNodeIds]);

  const displayEdges = useMemo<Edge[]>(() => {
    if (!executionStatusMap) return edges;
    return edges.map((e) => {
      const srcStatus = executionStatusMap[e.source];
      const completed = srcStatus === "completed";
      return {
        ...e,
        animated: completed || srcStatus === "running",
        style: {
          ...(e.style || {}),
          stroke: completed ? STATUS_COLORS.completed : e.style?.stroke,
        },
      };
    });
  }, [edges, executionStatusMap]);

  return (
    <div style={{ width: "100%", height: "100%" }}>
      <ReactFlowProvider>
        <ReactFlow
          nodes={displayNodes}
          edges={displayEdges}
          onNodesChange={readOnly ? undefined : onNodesChange}
          onEdgesChange={readOnly ? undefined : onEdgesChange}
          onConnect={onConnect}
          nodeTypes={nodeTypes}
          fitView
          nodesDraggable={!readOnly}
          nodesConnectable={!readOnly}
          elementsSelectable={!readOnly}
        >
          <Background variant={BackgroundVariant.Dots} gap={12} size={1} />
          <Controls />
          <MiniMap />
        </ReactFlow>
      </ReactFlowProvider>
      {mode === "design" && (
        <div style={{ position: "absolute", top: 10, right: 10, zIndex: 10 }}>
          <button
            onClick={handleSave}
            style={{
              padding: "8px 16px",
              background: "#4945ff",
              color: "white",
              border: "none",
              borderRadius: "4px",
              cursor: "pointer",
              fontWeight: "bold",
            }}
          >
            Save Workflow
          </button>
        </div>
      )}
    </div>
  );
}
