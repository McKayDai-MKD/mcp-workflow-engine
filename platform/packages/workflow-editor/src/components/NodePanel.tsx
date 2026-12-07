import React from "react";

interface NodeTypeInfo {
  type: string;
  label: string;
  category: string;
  icon: string;
}

const DEFAULT_NODE_TYPES: NodeTypeInfo[] = [
  { type: "start", label: "Start", category: "Flow", icon: "▶" },
  { type: "end", label: "End", category: "Flow", icon: "⏹" },
  { type: "condition", label: "Condition", category: "Flow", icon: "◇" },
  { type: "parallel", label: "Parallel", category: "Flow", icon: "⑃" },
  { type: "join", label: "Join", category: "Flow", icon: "⑂" },
  { type: "sub-workflow", label: "Sub Workflow", category: "Flow", icon: "⊞" },
  { type: "strapi-entity", label: "Content Ops", category: "Content", icon: "📄" },
  { type: "content-transform", label: "Transform", category: "Content", icon: "⇄" },
  { type: "ai-task", label: "AI Task", category: "AI", icon: "🤖" },
  { type: "ai-classify", label: "AI Classify", category: "AI", icon: "🏷" },
  { type: "ai-translate", label: "AI Translate", category: "AI", icon: "🌐" },
  { type: "ai-content-generate", label: "AI Generate", category: "AI", icon: "✏" },
  { type: "user-task", label: "Approval", category: "Human", icon: "👤" },
  { type: "notification", label: "Notify", category: "Human", icon: "🔔" },
  { type: "mcp-tool", label: "MCP Tool", category: "Integration", icon: "🔌" },
  { type: "webhook", label: "Webhook", category: "Integration", icon: "🌍" },
  { type: "timer", label: "Timer", category: "Schedule", icon: "⏰" },
  { type: "wait-event", label: "Wait Event", category: "Schedule", icon: "⏳" },
];

interface NodePanelProps {
  onAddNode?: (type: string, label: string) => void;
}

export function NodePanel({ onAddNode }: NodePanelProps) {
  const categories = [...new Set(DEFAULT_NODE_TYPES.map((n) => n.category))];

  const onDragStart = (event: React.DragEvent, nodeType: string, label: string) => {
    event.dataTransfer.setData("application/reactflow-type", nodeType);
    event.dataTransfer.setData("application/reactflow-label", label);
    event.dataTransfer.effectAllowed = "move";
  };

  return (
    <div style={{
      width: 200, background: "#fafafa", borderRight: "1px solid #ddd",
      padding: 12, overflowY: "auto", height: "100%"
    }}>
      <h4 style={{ margin: "0 0 12px", fontSize: 14 }}>Node Library</h4>
      {categories.map((cat) => (
        <div key={cat} style={{ marginBottom: 16 }}>
          <div style={{ fontSize: 11, fontWeight: "bold", color: "#666", marginBottom: 6, textTransform: "uppercase" }}>
            {cat}
          </div>
          {DEFAULT_NODE_TYPES.filter((n) => n.category === cat).map((nt) => (
            <div
              key={nt.type}
              draggable
              onDragStart={(e) => onDragStart(e, nt.type, nt.label)}
              onClick={() => onAddNode?.(nt.type, nt.label)}
              style={{
                padding: "6px 10px", marginBottom: 4, borderRadius: 4,
                background: "#fff", border: "1px solid #ddd", cursor: "grab",
                fontSize: 12, display: "flex", alignItems: "center", gap: 6
              }}
            >
              <span>{nt.icon}</span>
              <span>{nt.label}</span>
            </div>
          ))}
        </div>
      ))}
    </div>
  );
}
