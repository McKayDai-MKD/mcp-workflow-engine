import React from "react";
import { Handle, Position, type NodeProps } from "reactflow";
import { statusBorder } from "./status";

export function UserTaskNode({ data }: NodeProps) {
  return (
    <div style={{
      background: "#fff8e1", border: `2px solid ${statusBorder(data.status, "#ff9800")}`, borderRadius: 8,
      padding: "10px 16px", minWidth: 120, textAlign: "center", fontSize: 13, fontWeight: 500
    }}>
      <Handle type="target" position={Position.Top} />
      👤 {data.label || "User Task"}
      <Handle type="source" position={Position.Bottom} />
    </div>
  );
}
