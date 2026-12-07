import React from "react";
import { Handle, Position, type NodeProps } from "reactflow";
import { statusBorder } from "./status";

export function AINode({ data }: NodeProps) {
  return (
    <div style={{
      background: "#f3e5f5", border: `2px solid ${statusBorder(data.status, "#9c27b0")}`, borderRadius: 8,
      padding: "10px 16px", minWidth: 120, textAlign: "center", fontSize: 13, fontWeight: 500
    }}>
      <Handle type="target" position={Position.Top} />
      🤖 {data.label || "AI Task"}
      <Handle type="source" position={Position.Bottom} />
    </div>
  );
}
