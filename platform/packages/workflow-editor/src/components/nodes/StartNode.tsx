import React from "react";
import { Handle, Position, type NodeProps } from "reactflow";
import { statusRing } from "./status";

export function StartNode({ data }: NodeProps) {
  return (
    <div style={{
      background: "#4caf50", color: "#fff", borderRadius: "50%",
      width: 60, height: 60, display: "flex", alignItems: "center",
      justifyContent: "center", fontWeight: "bold", fontSize: 12,
      boxShadow: `0 0 0 3px ${statusRing(data.status)}`
    }}>
      <Handle type="source" position={Position.Bottom} />
      {data.label || "Start"}
    </div>
  );
}
