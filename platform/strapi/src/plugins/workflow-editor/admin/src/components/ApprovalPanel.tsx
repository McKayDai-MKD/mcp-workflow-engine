import React, { useState, useEffect, useCallback } from "react";
import { useParams } from "react-router-dom";
import { Button, Box, Typography, Loader, Alert } from "@strapi/design-system";

/**
 * 注入 content-manager 编辑页侧边栏的审批面板（demo 版）。
 * 仅对 api::article.article 生效：未发起审核时显示「发起审核」，有 suspended 实例时显示 批准/拒绝/取消。
 * 返回 { title, content } 描述对象（addEditViewSidePanel 的 PanelComponent 契约）。
 */
type Instance = {
  documentId: string;
  status: string;
};

export function ApprovalPanel() {
  const { slug, id, documentId } = useParams() as {
    slug?: string;
    id?: string;
    documentId?: string;
  };
  const entityId = documentId || id;

  const [instances, setInstances] = useState<Instance[]>([]);
  const [loading, setLoading] = useState(false);
  const [acting, setActing] = useState(false);
  const [message, setMessage] = useState<string | null>(null);

  const isArticle = slug === "api::article.article";

  const refresh = useCallback(async () => {
    if (!isArticle || !entityId) return;
    setLoading(true);
    try {
      const res = await fetch(
        `/api/workflow-editor/instances/by-entity?contentType=${encodeURIComponent(slug)}&documentId=${encodeURIComponent(entityId)}`
      );
      const json = await res.json();
      setInstances(json.data || []);
    } catch (e) {
      setInstances([]);
    }
    setLoading(false);
  }, [isArticle, slug, entityId]);

  useEffect(() => {
    refresh();
    // 轮询：发起/审批是异步的（引擎经 RabbitMQ 处理），轮询让面板能自动切到「待审批」态
    const timer = setInterval(refresh, 3000);
    return () => clearInterval(timer);
  }, [refresh]);

  if (!isArticle || !entityId || entityId === "create") return null;

  const pending = instances.find((i) => i.status === "suspended") ?? null;

  const doApprove = async (action: "approve" | "reject") => {
    if (!pending) return;
    setActing(true);
    setMessage(null);
    try {
      const res = await fetch(`/api/workflow-editor/instances/${pending.documentId}/resume`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action }),
      });
      if (!res.ok) setMessage(`审批失败: ${res.status}`);
      await refresh();
    } catch (e: any) {
      setMessage(`审批错误: ${e.message}`);
    }
    setActing(false);
  };

  const doCancel = async () => {
    if (!pending) return;
    setActing(true);
    setMessage(null);
    try {
      await fetch(`/api/workflow-editor/instances/${pending.documentId}/cancel`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({}),
      });
      await refresh();
    } catch (e: any) {
      setMessage(`取消错误: ${e.message}`);
    }
    setActing(false);
  };

  const doTrigger = async () => {
    setActing(true);
    setMessage(null);
    try {
      const res = await fetch(`/api/workflow-editor/workflow-instances/trigger`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ contentType: slug, documentId: entityId }),
      });
      if (!res.ok) setMessage(`发起失败: ${res.status}`);
      await refresh();
    } catch (e: any) {
      setMessage(`发起错误: ${e.message}`);
    }
    setActing(false);
  };

  return {
    title: "Pulse 工作流",
    content: (
      <Box>
        {message && (
          <Box marginBottom={2}>
            <Alert variant="danger" title={message} />
          </Box>
        )}
        {loading ? (
          <Loader small>Loading...</Loader>
        ) : pending ? (
          <Box>
            <Typography variant="pi" fontWeight="bold">
              待人工审批
            </Typography>
            <Box style={{ display: "flex", gap: 8, marginTop: 8, flexWrap: "wrap" }}>
              <Button loading={acting} onClick={() => doApprove("approve")}>
                ✓ 批准
              </Button>
              <Button loading={acting} variant="secondary" onClick={() => doApprove("reject")}>
                ✗ 拒绝
              </Button>
              <Button loading={acting} variant="danger" onClick={doCancel}>
                取消
              </Button>
            </Box>
          </Box>
        ) : (
          <Box>
            <Typography variant="pi">该内容尚未发起审核。</Typography>
            <Box style={{ marginTop: 8 }}>
              <Button loading={acting} onClick={doTrigger}>
                发起审核
              </Button>
            </Box>
          </Box>
        )}
      </Box>
    ),
  };
}

export default ApprovalPanel;
