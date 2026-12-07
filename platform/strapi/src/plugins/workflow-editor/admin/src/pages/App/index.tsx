import React, { useState, useEffect, useCallback, useMemo } from "react";
import {
  Box,
  Typography,
  SingleSelect,
  SingleSelectOption,
  Loader,
  Alert,
  Button,
  TextInput,
} from "@strapi/design-system";
import { ReactFlow, ReactFlowProvider, Background, Controls, MiniMap, addEdge, useNodesState, useEdgesState, BackgroundVariant, Handle, Position } from "reactflow";
import "reactflow/dist/style.css";
import type { Connection, Node, Edge } from "reactflow";
import {
  WorkflowEditor,
  ExecutionTimeline,
  WorkflowStats,
  buildExecutionStatusMap,
  strapiToReactFlow,
  STATUS_COLORS,
  type InstanceSummary,
  type NodeExecution,
} from "@pulse/workflow-editor";

const designNodeTypes = {
  start: ({ data }: any) => (
    <div style={{ background: "#4caf50", color: "#fff", borderRadius: "50%", width: 60, height: 60, display: "flex", alignItems: "center", justifyContent: "center", fontWeight: "bold", fontSize: 12 }}>
      {data.label || "Start"}
      <Handle type="source" position={Position.Bottom} style={{ background: "#4caf50" }} />
    </div>
  ),
  end: ({ data }: any) => (
    <div style={{ background: "#f44336", color: "#fff", borderRadius: "50%", width: 60, height: 60, display: "flex", alignItems: "center", justifyContent: "center", fontWeight: "bold", fontSize: 12 }}>
      {data.label || "End"}
      <Handle type="target" position={Position.Top} style={{ background: "#f44336" }} />
    </div>
  ),
  default: ({ data }: any) => (
    <div style={{ background: "#fff", border: "2px solid #4945ff", borderRadius: 8, padding: "10px 16px", minWidth: 120, textAlign: "center", boxShadow: "0 2px 4px rgba(0,0,0,0.1)", fontSize: 13, fontWeight: 500 }}>
      <Handle type="target" position={Position.Top} />
      {data.label || data.type || "Node"}
      <Handle type="source" position={Position.Bottom} />
    </div>
  ),
};

type View = "design" | "runs";

export default function App() {
  const [workflows, setWorkflows] = useState<any[]>([]);
  const [selected, setSelected] = useState<string | null>(null);
  const [workflow, setWorkflow] = useState<any>(null);
  const [view, setView] = useState<View>("design");

  // design state
  const [nodes, setNodes, onNodesChange] = useNodesState([]);
  const [edges, setEdges, onEdgesChange] = useEdgesState([]);

  // runs state
  const [instances, setInstances] = useState<InstanceSummary[]>([]);
  const [selectedInstance, setSelectedInstance] = useState<string | null>(null);
  const [executions, setExecutions] = useState<NodeExecution[]>([]);
  const [note, setNote] = useState("");
  const [acting, setActing] = useState(false);

  const [loading, setLoading] = useState(false);
  const [message, setMessage] = useState<string | null>(null);

  useEffect(() => {
    // 分页拉全量（content-api 默认 pageSize=25，会漏掉旧工作流——含带 suspended 实例的种子工作流）
    (async () => {
      try {
        const all: any[] = [];
        let page = 1;
        let pageCount = 1;
        do {
          const res = await fetch(
            `/api/workflows?sort=createdAt:desc&pagination[pageSize]=100&pagination[page]=${page}`,
            { headers: { "Content-Type": "application/json" } }
          );
          const d = await res.json();
          all.push(...(d.data || []));
          pageCount = d.meta?.pagination?.pageCount ?? 1;
          page += 1;
        } while (page <= pageCount);
        setWorkflows(all);
      } catch (e) {
        console.error(e);
      }
    })();
  }, []);

  const loadWorkflow = useCallback(async (docId: string) => {
    setLoading(true);
    setSelectedInstance(null);
    setExecutions([]);
    try {
      // 引擎 JDBC 直写 workflows 表绕过 Strapi draftAndPublish，详情端点 /api/workflows/:id 返回 null；
      // 列表 /api/workflows 已返回完整 nodes/edges，直接从列表取。
      let wf = workflows.find((w) => w.documentId === docId);
      if (!wf) {
        const res = await fetch(`/api/workflows/${docId}`, { headers: { "Content-Type": "application/json" } });
        const json = await res.json();
        wf = json.data;
      }
      if (!wf) {
        setMessage("Workflow not found");
        setLoading(false);
        return;
      }
      setWorkflow(wf);
      const rfnodes: Node[] = (wf.nodes || []).map((n: any) => ({
        id: n.id,
        type: n.type === "start" ? "start" : n.type === "end" ? "end" : "default",
        position: n.position || { x: Math.random() * 400, y: Math.random() * 300 },
        data: { label: n.label, config: n.config || {} },
      }));
      const rfedges: Edge[] = (wf.edges || []).map((e: any) => ({
        id: e.id,
        source: e.source,
        target: e.target,
        label: e.label || undefined,
        animated: true,
        style: { stroke: "#4945ff" },
      }));
      setNodes(rfnodes);
      setEdges(rfedges);

      // also load instances for this workflow (runs view)
      const instRes = await fetch(`/api/workflow-editor/workflows/${docId}/instances`, { headers: { "Content-Type": "application/json" } });
      const instJson = await instRes.json();
      setInstances(instJson.data || []);
    } catch (e) {
      console.error(e);
    }
    setLoading(false);
  }, [workflows, setNodes, setEdges]);

  const loadExecutions = useCallback(async (instanceDocId: string) => {
    try {
      const res = await fetch(`/api/workflow-editor/instances/${instanceDocId}/executions`, { headers: { "Content-Type": "application/json" } });
      const json = await res.json();
      setExecutions(json.data || []);
    } catch (e) {
      console.error(e);
      setExecutions([]);
    }
  }, []);

  const onConnect = useCallback((connection: Connection) => {
    setEdges((eds) => addEdge({ ...connection, animated: true, style: { stroke: "#4945ff" } }, eds));
  }, [setEdges]);

  const handleSave = useCallback(async () => {
    if (!selected) return;
    setLoading(true);
    try {
      const body = {
        data: {
          nodes: nodes.map((n) => ({
            id: n.id,
            type: n.type === "start" ? "start" : n.type === "end" ? "end" : "strapi-entity",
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
        },
      };
      const res = await fetch(`/api/workflows/${selected}`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body),
      });
      setMessage(res.ok ? "Saved successfully!" : "Save failed: " + res.status);
    } catch (e: any) {
      setMessage("Error: " + e.message);
    }
    setLoading(false);
    setTimeout(() => setMessage(null), 3000);
  }, [selected, nodes, edges]);

  const handleAddNode = useCallback((type: string, label: string) => {
    const newNode: Node = {
      id: `${type}-${Date.now()}`,
      type: type === "start" ? "start" : type === "end" ? "end" : "default",
      position: { x: Math.random() * 400 + 50, y: Math.random() * 300 + 50 },
      data: { label, config: {} },
    };
    setNodes((nds) => [...nds, newNode]);
  }, [setNodes]);

  const currentInstance = useMemo(
    () => instances.find((i) => i.documentId === selectedInstance) ?? null,
    [instances, selectedInstance]
  );

  const executionStatusMap = useMemo(
    () => buildExecutionStatusMap(executions),
    [executions]
  );

  const instanceFlow = useMemo(() => {
    if (!workflow) return { nodes: [], edges: [] };
    return strapiToReactFlow(workflow);
  }, [workflow]);

  const isLive = useMemo(
    () => !!(currentInstance && ["running", "suspended"].includes(currentInstance.status)),
    [currentInstance]
  );

  // 待审批：suspended 且当前节点是 user-task
  const approvalNode = useMemo(() => {
    if (!workflow || !currentInstance) return null;
    const currentIds: string[] = currentInstance.currentNodeIds ?? [];
    return (workflow.nodes || []).find((n: any) => currentIds.includes(n.id) && n.type === "user-task") ?? null;
  }, [workflow, currentInstance]);

  const approvalActions: string[] = useMemo(() => approvalNode?.config?.actions ?? [], [approvalNode]);

  const refreshRuns = useCallback(async () => {
    if (!selected) return;
    const [instRes, execRes] = await Promise.all([
      fetch(`/api/workflow-editor/workflows/${selected}/instances`, { headers: { "Content-Type": "application/json" } }),
      selectedInstance ? fetch(`/api/workflow-editor/instances/${selectedInstance}/executions`, { headers: { "Content-Type": "application/json" } }) : Promise.resolve(null),
    ]);
    const instJson = await instRes.json();
    setInstances(instJson.data || []);
    if (execRes) {
      const execJson = await execRes.json();
      setExecutions(execJson.data || []);
    }
  }, [selected, selectedInstance]);

  const handleApprove = useCallback(async (action: string) => {
    if (!currentInstance) return;
    setActing(true);
    try {
      const res = await fetch(`/api/workflow-editor/instances/${currentInstance.documentId}/resume`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action, note: note || undefined }),
      });
      setNote("");
      if (res.ok) {
        await refreshRuns();
      } else {
        setMessage(`审批失败: ${res.status}`);
      }
    } catch (e: any) {
      setMessage(`审批错误: ${e.message}`);
    }
    setActing(false);
  }, [currentInstance, note, refreshRuns]);

  const handleCancel = useCallback(async () => {
    if (!currentInstance) return;
    setActing(true);
    try {
      const res = await fetch(`/api/workflow-editor/instances/${currentInstance.documentId}/cancel`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({}),
      });
      if (res.ok) {
        await refreshRuns();
      } else {
        setMessage(`取消失败: ${res.status}`);
      }
    } catch (e: any) {
      setMessage(`取消错误: ${e.message}`);
    }
    setActing(false);
  }, [currentInstance, refreshRuns]);

  // Live monitoring (S18): poll a running/suspended instance so the canvas
  // highlight, timeline and stats stay up to date in real time.
  useEffect(() => {
    if (!isLive || !selected || !selectedInstance) return;
    const headers = { "Content-Type": "application/json" };
    const timer = setInterval(async () => {
      try {
        const [instRes, execRes] = await Promise.all([
          fetch(`/api/workflow-editor/workflows/${selected}/instances`, { headers }),
          fetch(`/api/workflow-editor/instances/${selectedInstance}/executions`, { headers }),
        ]);
        const instJson = await instRes.json();
        const execJson = await execRes.json();
        setInstances(instJson.data || []);
        setExecutions(execJson.data || []);
      } catch (e) {
        console.error(e);
      }
    }, 2000);
    return () => clearInterval(timer);
  }, [isLive, selected, selectedInstance]);

  return (
    <Box padding={6}>
      <Typography variant="alpha">Workflow Editor</Typography>
      {message && (
        <Box marginTop={2} marginBottom={2}>
          <Alert variant="success" title={message} />
        </Box>
      )}

      <Box marginTop={4} marginBottom={4}>
        <SingleSelect placeholder="Select a workflow..." value={selected} onChange={(val: string) => { setSelected(val); if (val) loadWorkflow(val); }}>
          {workflows.map((wf) => (
            <SingleSelectOption key={wf.documentId} value={wf.documentId}>
              {wf.name} (v{wf.version || 1})
            </SingleSelectOption>
          ))}
        </SingleSelect>
      </Box>

      <Box marginBottom={4} style={{ display: "flex", gap: 8 }}>
        <Button variant={view === "design" ? "default" : "secondary"} onClick={() => setView("design")}>
          ✏️ Design
        </Button>
        <Button variant={view === "runs" ? "default" : "secondary"} onClick={() => setView("runs")}>
          📊 Runs
        </Button>
      </Box>

      {loading && <Loader>Loading...</Loader>}

      {selected && !loading && view === "design" && (
        <>
          <Box marginBottom={2} style={{ display: "flex", gap: 8 }}>
            <Button onClick={() => handleAddNode("strapi-entity", "New Task")}>+ Add Task</Button>
            <Button onClick={() => handleAddNode("condition", "Condition")}>+ Add Condition</Button>
            <Button variant="secondary" onClick={handleSave}>💾 Save</Button>
          </Box>
          <Box style={{ height: 600, border: "1px solid #eaeaef", borderRadius: 4, background: "#fafafa" }}>
            <ReactFlowProvider>
              <ReactFlow
                nodes={nodes}
                edges={edges}
                onNodesChange={onNodesChange}
                onEdgesChange={onEdgesChange}
                onConnect={onConnect}
                nodeTypes={designNodeTypes}
                fitView
              >
                <Background variant={BackgroundVariant.Dots} gap={12} size={1} />
                <Controls />
                <MiniMap />
              </ReactFlow>
            </ReactFlowProvider>
          </Box>
        </>
      )}

      {selected && !loading && view === "runs" && (
        <>
          <Box marginBottom={3}>
            <SingleSelect placeholder="Select an instance..." value={selectedInstance} onChange={(val: string) => { setSelectedInstance(val); loadExecutions(val); }}>
              {instances.map((inst) => (
                <SingleSelectOption key={inst.documentId} value={inst.documentId}>
                  {inst.status} · {inst.documentId.slice(0, 8)}
                </SingleSelectOption>
              ))}
            </SingleSelect>
          </Box>

          {currentInstance && (
            <Box marginBottom={3} style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
              <span style={{ fontSize: 12, fontWeight: 700, padding: "3px 10px", borderRadius: 999, textTransform: "uppercase", background: STATUS_COLORS[currentInstance.status] ?? "#9e9e9e", color: "#fff" }}>
                {currentInstance.status}
              </span>
              {isLive && (
                <span style={{ fontSize: 12, fontWeight: 700, padding: "3px 10px", borderRadius: 999, background: "#2196f3", color: "#fff" }}>
                  ● LIVE
                </span>
              )}
              <span style={{ fontSize: 12, color: "#666" }}>
                started {currentInstance.startedAt ? new Date(currentInstance.startedAt).toLocaleTimeString("en-US", { hour12: false }) : "—"}
                {currentInstance.completedAt ? ` · completed ${new Date(currentInstance.completedAt).toLocaleTimeString("en-US", { hour12: false })}` : ""}
              </span>
            </Box>
          )}

          {currentInstance?.status === "suspended" && approvalActions.length > 0 && (
            <Box marginBottom={3} padding={3} style={{ border: "1px solid #ffb74d", borderRadius: 4, background: "#fff8e1" }}>
              <Typography variant="beta" style={{ marginBottom: 8 }}>待人工审批</Typography>
              <Box style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
                {approvalActions.map((action) => (
                  <Button key={action} loading={acting} onClick={() => handleApprove(action)}>
                    {action === "approve" ? "✓ 批准" : action === "reject" ? "✗ 拒绝" : action}
                  </Button>
                ))}
                <Button variant="danger" loading={acting} onClick={handleCancel}>取消</Button>
                <TextInput placeholder="审批意见（可选）" value={note} onChange={(e: any) => setNote(e.target.value)} />
              </Box>
            </Box>
          )}

          <Box marginBottom={3}>
            <WorkflowStats instances={instances} />
          </Box>

          <Box marginBottom={3} style={{ height: 480, border: "1px solid #eaeaef", borderRadius: 4, background: "#fafafa" }}>
            <WorkflowEditor
              apiBaseUrl=""
              mode="instance"
              readOnly
              initialNodes={instanceFlow.nodes}
              initialEdges={instanceFlow.edges}
              executionStatusMap={executionStatusMap}
              currentNodeIds={currentInstance?.currentNodeIds ?? []}
            />
          </Box>

          <Box padding={3} style={{ border: "1px solid #eaeaef", borderRadius: 4, background: "#fff" }}>
            <Typography variant="beta" style={{ marginBottom: 8 }}>
              Execution timeline
            </Typography>
            <ExecutionTimeline executions={executions} />
          </Box>
        </>
      )}

      {!selected && !loading && (
        <Alert variant="default" title="Getting Started">
          Select a workflow from the dropdown above to start editing or view runs.
        </Alert>
      )}
    </Box>
  );
}
