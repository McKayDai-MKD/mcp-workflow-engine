import { useState, useCallback, useEffect } from "react";

export interface InstanceStatus {
  documentId: string;
  status: string;
  currentNodeIds: string[];
  context: Record<string, any>;
  startedAt: string;
  completedAt: string | null;
}

export function useInstance(apiBaseUrl: string, authToken?: string) {
  const [instance, setInstance] = useState<InstanceStatus | null>(null);
  const [polling, setPolling] = useState(false);

  const headers: Record<string, string> = { "Content-Type": "application/json" };
  if (authToken) headers["Authorization"] = `Bearer ${authToken}`;

  const loadInstance = useCallback(async (id: string) => {
    const res = await fetch(`${apiBaseUrl}/api/workflow-instances/${id}`, { headers });
    if (!res.ok) return;
    const json = await res.json();
    setInstance(json.data);
  }, [apiBaseUrl, authToken]);

  const startPolling = useCallback((instanceId: string, intervalMs = 2000) => {
    setPolling(true);
    loadInstance(instanceId);
    const timer = setInterval(() => loadInstance(instanceId), intervalMs);
    return () => { clearInterval(timer); setPolling(false); };
  }, [loadInstance]);

  return { instance, polling, loadInstance, startPolling };
}
