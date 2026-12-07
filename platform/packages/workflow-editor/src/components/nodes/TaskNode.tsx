import React from "react";
import { Handle, Position, type NodeProps } from "reactflow";
import { statusBorder } from "./status";

export function TaskNode({ data }: NodeProps) {
  return (
    <div style={{
      background: "#fff", border: `2px solid ${statusBorder(data.status, "#4945ff")}`, borderRadius: 8,
      padding: "10px 16px", minWidth: 120, textAlign: "center",
      boxShadow: "0 2px 4px rgba(0,0,0,0.1)", fontSize: 13, fontWeight: 500
    }}>
      <Handle type="target" position={Position.Top} />
      {data.label || "Task"}
      <Handle type="source" position={Position.Bottom} />
    </div>
  );
}
