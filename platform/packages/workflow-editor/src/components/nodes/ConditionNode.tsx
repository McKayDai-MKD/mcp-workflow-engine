import React from "react";
import { Handle, Position, type NodeProps } from "reactflow";
import { statusBorder } from "./status";

export function ConditionNode({ data }: NodeProps) {
  return (
    <div style={{
      background: "#fff3e0", border: `2px solid ${statusBorder(data.status, "#ff9800")}`, borderRadius: 4,
      padding: "10px 16px", minWidth: 100, textAlign: "center",
      transform: "rotate(0deg)", fontSize: 13, fontWeight: 500
    }}>
      <Handle type="target" position={Position.Top} />
      {data.label || "Condition"}
      <Handle type="source" position={Position.Bottom} id="true" style={{ left: "25%" }} />
      <Handle type="source" position={Position.Bottom} id="false" style={{ left: "75%" }} />
    </div>
  );
}
