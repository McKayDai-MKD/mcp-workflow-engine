import React, { useState, useEffect } from "react";
import type { Node } from "reactflow";

interface PropertiesPanelProps {
  selectedNode: Node | null;
  onUpdateNode?: (nodeId: string, data: any) => void;
}

export function PropertiesPanel({ selectedNode, onUpdateNode }: PropertiesPanelProps) {
  const [label, setLabel] = useState("");
  const [config, setConfig] = useState<Record<string, any>>({});

  useEffect(() => {
    if (selectedNode) {
      setLabel(selectedNode.data?.label || "");
      setConfig(selectedNode.data?.config || {});
    }
  }, [selectedNode]);

  if (!selectedNode) {
    return (
      <div style={{ width: 260, padding: 16, background: "#fafafa", borderLeft: "1px solid #ddd" }}>
        <p style={{ color: "#999", fontSize: 13 }}>Select a node to edit its properties</p>
      </div>
    );
  }

  const handleSave = () => {
    onUpdateNode?.(selectedNode.id, { ...selectedNode.data, label, config });
  };

  return (
    <div style={{ width: 260, padding: 16, background: "#fafafa", borderLeft: "1px solid #ddd", overflowY: "auto" }}>
      <h4 style={{ margin: "0 0 12px", fontSize: 14 }}>Properties</h4>

      <div style={{ marginBottom: 12 }}>
        <label style={{ display: "block", fontSize: 12, marginBottom: 4, fontWeight: "bold" }}>Node ID</label>
        <input readOnly value={selectedNode.id} style={{
          width: "100%", padding: "4px 8px", border: "1px solid #ddd",
          borderRadius: 4, fontSize: 12, background: "#eee"
        }} />
      </div>

      <div style={{ marginBottom: 12 }}>
        <label style={{ display: "block", fontSize: 12, marginBottom: 4, fontWeight: "bold" }}>Label</label>
        <input value={label} onChange={(e) => setLabel(e.target.value)} style={{
          width: "100%", padding: "4px 8px", border: "1px solid #ddd", borderRadius: 4, fontSize: 12
        }} />
      </div>

      <div style={{ marginBottom: 12 }}>
        <label style={{ display: "block", fontSize: 12, marginBottom: 4, fontWeight: "bold" }}>Type</label>
        <input readOnly value={selectedNode.type || "unknown"} style={{
          width: "100%", padding: "4px 8px", border: "1px solid #ddd",
          borderRadius: 4, fontSize: 12, background: "#eee"
        }} />
      </div>

      <button onClick={handleSave} style={{
        width: "100%", padding: "8px", background: "#4945ff", color: "#fff",
        border: "none", borderRadius: 4, cursor: "pointer", fontWeight: "bold", fontSize: 13
      }}>
        Apply
      </button>
    </div>
  );
}
