import { useState, useCallback } from "react";
import type { Node, Edge } from "reactflow";
import { strapiToReactFlow, reactFlowToStrapi, type StrapiWorkflow } from "../adapters/strapiAdapter";

export function useWorkflow(apiBaseUrl: string, authToken?: string) {
  const [workflow, setWorkflow] = useState<StrapiWorkflow | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const headers: Record<string, string> = { "Content-Type": "application/json" };
  if (authToken) headers["Authorization"] = `Bearer ${authToken}`;

  const loadWorkflow = useCallback(async (id: string): Promise<{ nodes: Node[]; edges: Edge[] }> => {
    setLoading(true);
    setError(null);
    try {
      const res = await fetch(`${apiBaseUrl}/api/workflows/${id}`, { headers });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const json = await res.json();
      const wf = json.data as StrapiWorkflow;
      setWorkflow(wf);
      return strapiToReactFlow(wf);
    } catch (e: any) {
      setError(e.message);
      return { nodes: [], edges: [] };
    } finally {
      setLoading(false);
    }
  }, [apiBaseUrl, authToken]);

  const saveWorkflow = useCallback(async (nodes: Node[], edges: Edge[], id?: string): Promise<StrapiWorkflow | null> => {
    setLoading(true);
    try {
      const data = reactFlowToStrapi(nodes, edges, workflow || undefined);
      const url = id ? `${apiBaseUrl}/api/workflows/${id}` : `${apiBaseUrl}/api/workflows`;
      const method = id ? "PUT" : "POST";
      const res = await fetch(url, { method, headers, body: JSON.stringify({ data }) });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const json = await res.json();
      setWorkflow(json.data);
      return json.data;
    } catch (e: any) {
      setError(e.message);
      return null;
    } finally {
      setLoading(false);
    }
  }, [apiBaseUrl, authToken, workflow]);

  return { workflow, loading, error, loadWorkflow, saveWorkflow };
}
