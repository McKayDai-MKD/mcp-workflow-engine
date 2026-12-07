"""
Pulse 引擎能力 demo —— 确定性构造（非 LLM agent），逐个演示引擎的复杂编排能力。

与 pulse_demo.py 互补：
  - pulse_demo.py  演示「LLM 智能体经 MCP 动态编排」（场景 2 核心）
  - engine_demo.py 演示「引擎复杂能力真的能跑」（并行/定时/子流程/AI）

覆盖 5 个场景（复杂度递增）：
  1. parallel/join 并行汇聚（fan-out + ALL 汇聚）
  2. timer 定时器（挂起 → 延迟自动恢复）
  3. wait-event 等待事件（挂起 → 超时恢复）
  4. sub-workflow 子流程（父挂起 → 子执行 → 子完成回 resume 父）
  5. ai-classify AI 分类（AI 节点接真实 LLM）

前置：MCP Server(8091) + executor + eventbus 在跑；AI 场景需 ANTHROPIC_AUTH_TOKEN。
"""
import json
import time
import urllib.request

MCP_BASE = "http://localhost:8091/mcp"


class MCPClient:
    def __init__(self, base):
        self.base = base
        self.session = None

    def _post(self, body, read=True):
        req = urllib.request.Request(self.base, data=json.dumps(body).encode(), method="POST")
        req.add_header("Content-Type", "application/json")
        req.add_header("Accept", "application/json, text/event-stream")
        if self.session:
            req.add_header("Mcp-Session-Id", self.session)
        resp = urllib.request.urlopen(req, timeout=60)
        sid = resp.headers.get("Mcp-Session-Id")
        if sid:
            self.session = sid
        if not read:
            return None
        raw = resp.read().decode()
        ct = resp.headers.get("Content-Type", "")
        if "event-stream" in ct:
            for line in raw.splitlines():
                if line.startswith("data:"):
                    return json.loads(line[5:].strip())
        return json.loads(raw)

    def initialize(self):
        self._post({"jsonrpc": "2.0", "id": 1, "method": "initialize",
                    "params": {"protocolVersion": "2025-06-18", "capabilities": {},
                               "clientInfo": {"name": "engine-demo", "version": "1.0"}}})
        try:
            self._post({"jsonrpc": "2.0", "method": "notifications/initialized"}, read=False)
        except Exception:
            pass

    def call_tool(self, name, arguments):
        r = self._post({"jsonrpc": "2.0", "id": 3, "method": "tools/call",
                        "params": {"name": name, "arguments": arguments}})
        if "error" in r:
            return {"__error__": r["error"]}
        texts = [c["text"] for c in r["result"].get("content", []) if c.get("type") == "text"]
        return json.loads("\n".join(texts))


def get_inst(mcp, iid):
    return mcp.call_tool("get_instance", {"instanceId": iid}).get("instance", {})


def wait_status(mcp, iid, statuses, timeout=40):
    deadline = time.time() + timeout
    while time.time() < deadline:
        st = get_inst(mcp, iid).get("status")
        if st in statuses:
            return get_inst(mcp, iid)
        time.sleep(0.4)
    return get_inst(mcp, iid)


def exec_rows(mcp, iid):
    r = mcp.call_tool("list_executions", {"instanceId": iid})
    return [(e.get("nodeId"), e.get("nodeType"), e.get("status")) for e in r.get("executions", [])]


def create(mcp, name, key, nodes, edges):
    mcp.call_tool("create_workflow", {"name": name, "key": key, "nodes": nodes, "edges": edges})


def show(inst, rows):
    print(f"  终态: {inst.get('status')}")
    for nid, ntype, st in rows:
        print(f"    {nid:6s} {ntype:14s} {st}")


# ---------------------------------------------------------------- 场景 1
def scenario_parallel_join(mcp, ts):
    key = f"demo-parallel-join-{ts}"
    print("\n" + "=" * 70)
    print(f"场景 1：parallel/join 并行汇聚 (key={key})")
    print("=" * 70)
    create(mcp, "Parallel Join", key,
           [
               {"id": "start", "type": "start", "label": "Start", "config": {}},
               {"id": "p", "type": "parallel", "label": "Fork", "config": {}},
               {"id": "a1", "type": "notification", "label": "Branch A", "config": {"channel": "in-app", "template": "A done"}},
               {"id": "b1", "type": "notification", "label": "Branch B", "config": {"channel": "in-app", "template": "B done"}},
               {"id": "j", "type": "join", "label": "Join ALL", "config": {"strategy": "ALL"}},
               {"id": "end", "type": "end", "label": "End", "config": {}},
           ],
           [
               {"id": "e1", "source": "start", "target": "p"},
               {"id": "e2", "source": "p", "target": "a1"},
               {"id": "e3", "source": "p", "target": "b1"},
               {"id": "e4", "source": "a1", "target": "j"},
               {"id": "e5", "source": "b1", "target": "j"},
               {"id": "e6", "source": "j", "target": "end"},
           ])
    r = mcp.call_tool("trigger_workflow", {"workflowKey": key, "input": {}})
    inst = wait_status(mcp, r["instanceId"], {"completed", "failed"})
    rows = exec_rows(mcp, r["instanceId"])
    show(inst, rows)
    ids = [x[0] for x in rows]
    ok = all(x in ids for x in ["a1", "b1", "j", "end"]) and inst.get("status") == "completed"
    print("  >>>", "✅ 并行 fan-out + 汇聚(ALL) + 继续执行" if ok else "❌ 异常")


# ---------------------------------------------------------------- 场景 2
def scenario_timer(mcp, ts):
    key = f"demo-timer-{ts}"
    print("\n" + "=" * 70)
    print(f"场景 2：timer 定时器，挂起 3s 自动恢复 (key={key})")
    print("=" * 70)
    create(mcp, "Timer", key,
           [
               {"id": "start", "type": "start", "label": "Start", "config": {}},
               {"id": "t", "type": "timer", "label": "Wait 3s", "config": {"delay_seconds": 3}},
               {"id": "n", "type": "notification", "label": "After timer", "config": {"channel": "in-app", "template": "timer done"}},
               {"id": "end", "type": "end", "label": "End", "config": {}},
           ],
           [
               {"id": "e1", "source": "start", "target": "t"},
               {"id": "e2", "source": "t", "target": "n"},
               {"id": "e3", "source": "n", "target": "end"},
           ])
    r = mcp.call_tool("trigger_workflow", {"workflowKey": key, "input": {}})
    st1 = wait_status(mcp, r["instanceId"], {"suspended", "completed", "failed"}).get("status")
    inst = wait_status(mcp, r["instanceId"], {"completed", "failed"})
    show(inst, exec_rows(mcp, r["instanceId"]))
    ok = st1 == "suspended" and inst.get("status") == "completed"
    print("  >>>", "✅ 挂起 → 延迟自动恢复 → 完成" if ok else "❌ 异常")


# ---------------------------------------------------------------- 场景 3
def scenario_waitevent(mcp, ts):
    key = f"demo-waitevent-{ts}"
    print("\n" + "=" * 70)
    print(f"场景 3：wait-event 等待事件，3s 超时恢复 (key={key})")
    print("=" * 70)
    create(mcp, "Wait Event", key,
           [
               {"id": "start", "type": "start", "label": "Start", "config": {}},
               {"id": "w", "type": "wait-event", "label": "Wait event", "config": {"event_type": "payment.done", "timeout_seconds": 3}},
               {"id": "n", "type": "notification", "label": "After wait", "config": {"channel": "in-app", "template": "wait timeout"}},
               {"id": "end", "type": "end", "label": "End", "config": {}},
           ],
           [
               {"id": "e1", "source": "start", "target": "w"},
               {"id": "e2", "source": "w", "target": "n"},
               {"id": "e3", "source": "n", "target": "end"},
           ])
    r = mcp.call_tool("trigger_workflow", {"workflowKey": key, "input": {}})
    st1 = wait_status(mcp, r["instanceId"], {"suspended", "completed", "failed"}).get("status")
    inst = wait_status(mcp, r["instanceId"], {"completed", "failed"})
    show(inst, exec_rows(mcp, r["instanceId"]))
    ok = st1 == "suspended" and inst.get("status") == "completed"
    print("  >>>", "✅ 挂起 → 超时恢复 → 完成" if ok else "❌ 异常")


# ---------------------------------------------------------------- 场景 4
def scenario_subworkflow(mcp, ts):
    child_key = f"demo-child-{ts}"
    parent_key = f"demo-parent-{ts}"
    print("\n" + "=" * 70)
    print(f"场景 4：sub-workflow 子流程 (child={child_key}, parent={parent_key})")
    print("=" * 70)
    create(mcp, "Child", child_key,
           [
               {"id": "start", "type": "start", "label": "Child Start", "config": {}},
               {"id": "cn", "type": "notification", "label": "Child done", "config": {"channel": "in-app", "template": "child completed"}},
               {"id": "end", "type": "end", "label": "Child End", "config": {}},
           ],
           [
               {"id": "e1", "source": "start", "target": "cn"},
               {"id": "e2", "source": "cn", "target": "end"},
           ])
    create(mcp, "Parent", parent_key,
           [
               {"id": "start", "type": "start", "label": "Parent Start", "config": {}},
               {"id": "sub", "type": "sub-workflow", "label": "Call child", "config": {"workflow_key": child_key}},
               {"id": "pn", "type": "notification", "label": "Parent done", "config": {"channel": "in-app", "template": "parent completed after child"}},
               {"id": "end", "type": "end", "label": "Parent End", "config": {}},
           ],
           [
               {"id": "e1", "source": "start", "target": "sub"},
               {"id": "e2", "source": "sub", "target": "pn"},
               {"id": "e3", "source": "pn", "target": "end"},
           ])
    r = mcp.call_tool("trigger_workflow", {"workflowKey": parent_key, "input": {}})
    pid = r["instanceId"]
    parent = wait_status(mcp, pid, {"completed", "failed"})
    print(f"  父实例终态: {parent.get('status')}")
    show(parent, exec_rows(mcp, pid))
    child_id = parent.get("context", {}).get("waiting_for_child_instance")
    if child_id:
        child = get_inst(mcp, child_id)
        print(f"  子实例({child_id[:8]}…) 状态: {child.get('status')}")
        for nid, ntype, st in exec_rows(mcp, child_id):
            print(f"    {nid:6s} {ntype:14s} {st}")
    pids = [x[0] for x in exec_rows(mcp, pid)]
    ok = parent.get("status") == "completed" and "sub" in pids and "pn" in pids and child_id
    print("  >>>", "✅ 父挂起 → 子执行 → 子完成回 resume 父 → 父到 end" if ok else "❌ 异常")


# ---------------------------------------------------------------- 场景 5
def scenario_ai(mcp, ts):
    key = f"demo-ai-{ts}"
    print("\n" + "=" * 70)
    print(f"场景 5：ai-classify AI 分类，接真实 LLM (key={key})")
    print("=" * 70)
    create(mcp, "AI Classify", key,
           [
               {"id": "start", "type": "start", "label": "Start", "config": {}},
               {"id": "cls", "type": "ai-classify", "label": "Classify", "config": {
                   "user_prompt_template": "把下面这句话分类成 spam 或 normal，只返回一个词：{{content}}"}},
               {"id": "n", "type": "notification", "label": "Show result", "config": {"channel": "in-app", "template": "分类结果={{ai_result}}"}},
               {"id": "end", "type": "end", "label": "End", "config": {}},
           ],
           [
               {"id": "e1", "source": "start", "target": "cls"},
               {"id": "e2", "source": "cls", "target": "n"},
               {"id": "e3", "source": "n", "target": "end"},
           ])
    r = mcp.call_tool("trigger_workflow", {"workflowKey": key, "input": {"content": "恭喜您中奖了，点击链接领取奖金"}})
    inst = wait_status(mcp, r["instanceId"], {"completed", "failed"}, timeout=60)
    print(f"  终态: {inst.get('status')}")
    rows = mcp.call_tool("list_executions", {"instanceId": r["instanceId"]}).get("executions", [])
    for e in rows:
        print(f"    {e.get('nodeId'):6s} {e.get('nodeType'):14s} {e.get('status'):12s} output={json.dumps(e.get('output'), ensure_ascii=False)[:120]}")
    cls_ok = any(e.get("nodeId") == "cls" and e.get("status") == "completed" for e in rows)
    print("  >>>", "✅ AI 节点真实调 LLM 并返回分类结果" if cls_ok and inst.get("status") == "completed" else "❌ AI 接不上 LLM")


def main():
    mcp = MCPClient(MCP_BASE)
    mcp.initialize()
    ts = int(time.time())

    print("=" * 70)
    print("Pulse 引擎能力 demo：并行汇聚 / 定时等待 / 子流程 / AI 编排")
    print("=" * 70)

    scenario_parallel_join(mcp, ts)
    scenario_timer(mcp, ts)
    scenario_waitevent(mcp, ts)
    scenario_subworkflow(mcp, ts)
    scenario_ai(mcp, ts)
    scenario_content_transform(mcp, ts)
    scenario_ai_family(mcp, ts)
    scenario_webhook(mcp, ts)
    scenario_strapi_entity(mcp, ts)
    scenario_mcp_tool(mcp, ts)
    scenario_error_retry(mcp, ts)

    print("\n[demo 结束]")


def exec_full(mcp, iid):
    return mcp.call_tool("list_executions", {"instanceId": iid}).get("executions", [])


# ---------------------------------------------------------------- 场景 6
def scenario_content_transform(mcp, ts):
    key = f"demo-transform-{ts}"
    print("\n" + "=" * 70)
    print(f"场景 6：content-transform 内容转换 (key={key})")
    print("=" * 70)
    create(mcp, "Content Transform", key,
           [
               {"id": "start", "type": "start", "label": "Start", "config": {}},
               {"id": "tr", "type": "content-transform", "label": "Transform", "config": {
                   "mappings": [
                       {"from": "amount", "to": "amount_num", "transform": "number"},
                       {"from": "paid", "to": "paid_bool", "transform": "boolean"},
                   ]}},
               {"id": "n", "type": "notification", "label": "Show", "config": {"channel": "in-app", "template": "amount_num={{amount_num}} paid_bool={{paid_bool}}"}},
               {"id": "end", "type": "end", "label": "End", "config": {}},
           ],
           [
               {"id": "e1", "source": "start", "target": "tr"},
               {"id": "e2", "source": "tr", "target": "n"},
               {"id": "e3", "source": "n", "target": "end"},
           ])
    r = mcp.call_tool("trigger_workflow", {"workflowKey": key, "input": {"amount": "5000", "paid": "true"}})
    inst = wait_status(mcp, r["instanceId"], {"completed", "failed"})
    print(f"  终态: {inst.get('status')}")
    for e in exec_full(mcp, r["instanceId"]):
        print(f"    {e.get('nodeId'):6s} {e.get('nodeType'):16s} {e.get('status'):12s} output={json.dumps(e.get('output'), ensure_ascii=False)[:120]}")
    tr_ok = any(e.get("nodeId") == "tr" and e.get("status") == "completed" for e in exec_full(mcp, r["instanceId"]))
    print("  >>>", "✅ 字段映射 + 类型转换(字符串→number/boolean)" if tr_ok and inst.get("status") == "completed" else "❌ 异常")


# ---------------------------------------------------------------- 场景 7
def scenario_ai_family(mcp, ts):
    key = f"demo-ai-family-{ts}"
    print("\n" + "=" * 70)
    print(f"场景 7：AI 家族（ai-translate → ai-content-generate → ai-task）(key={key})")
    print("=" * 70)
    create(mcp, "AI Family", key,
           [
               {"id": "start", "type": "start", "label": "Start", "config": {}},
               {"id": "tr", "type": "ai-translate", "label": "Translate", "config": {"user_prompt_template": "把下面的话翻译成英文，只返回译文：{{text}}"}},
               {"id": "gen", "type": "ai-content-generate", "label": "Summarize", "config": {"user_prompt_template": "用一句话概括这段话的核心意思，只返回概括：{{ai_result}}"}},
               {"id": "task", "type": "ai-task", "label": "Rewrite", "config": {"user_prompt_template": "把下面这句话改写成更正式的商务语气，只返回改写结果：{{ai_result}}"}},
               {"id": "n", "type": "notification", "label": "Show", "config": {"channel": "in-app", "template": "最终结果={{ai_result}}"}},
               {"id": "end", "type": "end", "label": "End", "config": {}},
           ],
           [
               {"id": "e1", "source": "start", "target": "tr"},
               {"id": "e2", "source": "tr", "target": "gen"},
               {"id": "e3", "source": "gen", "target": "task"},
               {"id": "e4", "source": "task", "target": "n"},
               {"id": "e5", "source": "n", "target": "end"},
           ])
    r = mcp.call_tool("trigger_workflow", {"workflowKey": key, "input": {"text": "我们公司的新产品上线了，欢迎大家购买"}})
    inst = wait_status(mcp, r["instanceId"], {"completed", "failed"}, timeout=60)
    print(f"  终态: {inst.get('status')}")
    for e in exec_full(mcp, r["instanceId"]):
        print(f"    {e.get('nodeId'):6s} {e.get('nodeType'):18s} {e.get('status'):12s} output={json.dumps(e.get('output'), ensure_ascii=False)[:120]}")
    all_ok = all(any(e.get("nodeId") == n and e.get("status") == "completed" for e in exec_full(mcp, r["instanceId"])) for n in ["tr", "gen", "task"])
    print("  >>>", "✅ 翻译 → 概括 → 改写 三个 AI 节点链式执行" if all_ok and inst.get("status") == "completed" else "❌ 异常")


# ---------------------------------------------------------------- 场景 8
def scenario_webhook(mcp, ts):
    key = f"demo-webhook-{ts}"
    print("\n" + "=" * 70)
    print(f"场景 8：webhook 调外部 HTTP（本地 mock）(key={key})")
    print("=" * 70)
    create(mcp, "Webhook", key,
           [
               {"id": "start", "type": "start", "label": "Start", "config": {}},
               {"id": "wh", "type": "webhook", "label": "Call hook", "config": {
                   "url": "http://127.0.0.1:8999/hook",
                   "method": "POST",
                   "body_template": "{\"order\": \"{{amount}}\"}"}},
               {"id": "n", "type": "notification", "label": "Show", "config": {"channel": "in-app", "template": "webhook_status={{webhook_status}}"}},
               {"id": "end", "type": "end", "label": "End", "config": {}},
           ],
           [
               {"id": "e1", "source": "start", "target": "wh"},
               {"id": "e2", "source": "wh", "target": "n"},
               {"id": "e3", "source": "n", "target": "end"},
           ])
    r = mcp.call_tool("trigger_workflow", {"workflowKey": key, "input": {"amount": 5000}})
    inst = wait_status(mcp, r["instanceId"], {"completed", "failed"})
    print(f"  终态: {inst.get('status')}")
    for e in exec_full(mcp, r["instanceId"]):
        print(f"    {e.get('nodeId'):6s} {e.get('nodeType'):14s} {e.get('status'):12s} output={json.dumps(e.get('output'), ensure_ascii=False)[:120]}")
    wh_ok = any(e.get("nodeId") == "wh" and e.get("status") == "completed" for e in exec_full(mcp, r["instanceId"]))
    print("  >>>", "✅ 外部 HTTP 调用 + response 回写" if wh_ok and inst.get("status") == "completed" else "❌ 异常")


# ---------------------------------------------------------------- 场景 9
def scenario_strapi_entity(mcp, ts):
    key = f"demo-strapi-entity-{ts}"
    print("\n" + "=" * 70)
    print(f"场景 9：strapi-entity 操作 Strapi 内容（create event-definition）(key={key})")
    print("=" * 70)
    create(mcp, "Strapi Entity", key,
           [
               {"id": "start", "type": "start", "label": "Start", "config": {}},
               {"id": "se", "type": "strapi-entity", "label": "Create entity", "config": {
                   "content_type": "event-definitions",
                   "operation": "create",
                   "fields": {"name": "{{event_name}}", "event_type": "{{event_type}}", "source": "webhook"}}},
               {"id": "n", "type": "notification", "label": "Show", "config": {"channel": "in-app", "template": "entity created: {{event_name}}"}},
               {"id": "end", "type": "end", "label": "End", "config": {}},
           ],
           [
               {"id": "e1", "source": "start", "target": "se"},
               {"id": "e2", "source": "se", "target": "n"},
               {"id": "e3", "source": "n", "target": "end"},
           ])
    r = mcp.call_tool("trigger_workflow", {"workflowKey": key, "input": {"event_name": f"demo-event-{ts}", "event_type": "order.created"}})
    inst = wait_status(mcp, r["instanceId"], {"completed", "failed"})
    print(f"  终态: {inst.get('status')}")
    for e in exec_full(mcp, r["instanceId"]):
        print(f"    {e.get('nodeId'):6s} {e.get('nodeType'):16s} {e.get('status'):12s} output={json.dumps(e.get('output'), ensure_ascii=False)[:120]}")
    se_ok = any(e.get("nodeId") == "se" and e.get("status") == "completed" for e in exec_full(mcp, r["instanceId"]))
    print("  >>>", "✅ 引擎调 Strapi content-api 创建实体" if se_ok and inst.get("status") == "completed" else "❌ 异常")


# ---------------------------------------------------------------- 场景 10
def scenario_mcp_tool(mcp, ts):
    key = f"demo-mcp-tool-{ts}"
    print("\n" + "=" * 70)
    print(f"场景 10：mcp-tool 调外部 MCP 工具（echo-demo/echo）(key={key})")
    print("=" * 70)
    create(mcp, "MCP Tool", key,
           [
               {"id": "start", "type": "start", "label": "Start", "config": {}},
               {"id": "mt", "type": "mcp-tool", "label": "Call MCP tool", "config": {"mcp_server": "echo-demo", "tool": "echo", "arguments": {"message": "hello from pulse"}}},
               {"id": "n", "type": "notification", "label": "Show", "config": {"channel": "in-app", "template": "mcp_tool_result={{mcp_tool_result}}"}},
               {"id": "end", "type": "end", "label": "End", "config": {}},
           ],
           [
               {"id": "e1", "source": "start", "target": "mt"},
               {"id": "e2", "source": "mt", "target": "n"},
               {"id": "e3", "source": "n", "target": "end"},
           ])
    r = mcp.call_tool("trigger_workflow", {"workflowKey": key, "input": {}})
    inst = wait_status(mcp, r["instanceId"], {"completed", "failed"})
    print(f"  终态: {inst.get('status')}")
    for e in exec_full(mcp, r["instanceId"]):
        print(f"    {e.get('nodeId'):6s} {e.get('nodeType'):14s} {e.get('status'):12s} output={json.dumps(e.get('output'), ensure_ascii=False)[:120]}")
    mt_ok = any(e.get("nodeId") == "mt" and e.get("status") == "completed" and "echo" in str(e.get("output", {}).get("mcp_tool_result", "")) for e in exec_full(mcp, r["instanceId"]))
    print("  >>>", "✅ mcp-tool 节点真实调用外部 MCP 工具（echo 返回）" if mt_ok and inst.get("status") == "completed" else "❌ 异常")


# ---------------------------------------------------------------- 场景 11
def scenario_error_retry(mcp, ts):
    key = f"demo-error-retry-{ts}"
    print("\n" + "=" * 70)
    print(f"场景 11：节点失败 → 重试 → failed（异常流程）(key={key})")
    print("=" * 70)
    create(mcp, "Error Retry", key,
           [
               {"id": "start", "type": "start", "label": "Start", "config": {}},
               {"id": "fail", "type": "webhook", "label": "Fail node", "config": {
                   "url": "http://127.0.0.1:1/unreachable", "method": "POST"}},
               {"id": "end", "type": "end", "label": "End", "config": {}},
           ],
           [
               {"id": "e1", "source": "start", "target": "fail"},
               {"id": "e2", "source": "fail", "target": "end"},
           ])
    r = mcp.call_tool("trigger_workflow", {"workflowKey": key, "input": {}})
    inst = wait_status(mcp, r["instanceId"], {"failed", "completed"}, timeout=60)
    print(f"  终态: {inst.get('status')}  retryCount={inst.get('retryCount')}")
    print(f"  errorLog={json.dumps(inst.get('errorLog'), ensure_ascii=False)[:300]}")
    for e in exec_full(mcp, r["instanceId"]):
        print(f"    {e.get('nodeId'):6s} {e.get('nodeType'):12s} {e.get('status'):12s}")
    ok = inst.get("status") == "failed" and (inst.get("retryCount") or 0) >= 3
    print("  >>>", "✅ 节点失败 → 重试 3 次 → failed（异常流程兜底）" if ok else "❌ 异常")


if __name__ == "__main__":
    main()
