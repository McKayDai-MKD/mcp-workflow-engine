"""
Pulse 产品 demo：让一个真实 LLM 智能体（DeepSeek）通过 MCP 协议
动态编排 → 触发 → 持续观测一条内容审核流水线。

    智能体 --MCP(Streamable HTTP)--> Pulse MCP Server --JDBC/RabbitMQ--> 共享 PG + 引擎

全程打印 agent 的思考 + 每次工具调用，作为验证/演示素材。
"""
import json
import os
import time
import urllib.request

MCP_BASE = "http://localhost:8091/mcp"
DEEPSEEK_URL = "https://api.deepseek.com/chat/completions"
DEEPSEEK_KEY = os.environ["ANTHROPIC_AUTH_TOKEN"]
MODEL = "deepseek-v4-pro"


# ---------- MCP Streamable HTTP client ----------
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
                               "clientInfo": {"name": "pulse-demo", "version": "1.0"}}})
        try:
            self._post({"jsonrpc": "2.0", "method": "notifications/initialized"}, read=False)
        except Exception:
            pass

    def list_tools(self):
        r = self._post({"jsonrpc": "2.0", "id": 2, "method": "tools/list"})
        return r["result"]["tools"]

    def call_tool(self, name, arguments):
        r = self._post({"jsonrpc": "2.0", "id": 3, "method": "tools/call",
                        "params": {"name": name, "arguments": arguments}})
        if "error" in r:
            return {"__error__": r["error"]}
        res = r["result"]
        texts = [c["text"] for c in res.get("content", []) if c.get("type") == "text"]
        return "\n".join(texts)


# ---------- DeepSeek (OpenAI-compatible) client ----------
def deepseek(messages, tools):
    body = {"model": MODEL, "messages": messages, "tools": tools, "max_tokens": 4000,
            "temperature": 0.2}
    req = urllib.request.Request(DEEPSEEK_URL, data=json.dumps(body).encode(), method="POST")
    req.add_header("Authorization", f"Bearer {DEEPSEEK_KEY}")
    req.add_header("Content-Type", "application/json")
    resp = urllib.request.urlopen(req, timeout=120)
    return json.loads(resp.read().decode())


def mcp_tools_to_openai(tools):
    return [{"type": "function", "function": {
        "name": t["name"], "description": t.get("description", ""),
        "parameters": t.get("inputSchema", {"type": "object", "properties": {}}),
    }} for t in tools]


SYSTEM = (
    "你是内容运营智能体，通过 MCP 工具集编排 Pulse 工作流平台。"
    "用业务语言（审核/发布/翻译/通知）思考。"
    "每次工具调用前，用一句话说明你要做什么、为什么。"
    "编排工作流时，先 list_node_types 了解可用节点和 config schema。"
    "create_workflow 的 nodes 是 [{id,type,label,config}]，edges 是 [{id,source,target,label?,condition?}]。"
    "user-task 人工审批节点的每个操作选项（config.actions）必须对应一条出边，出边 condition 等于选项值（如 approve→通知买家、reject→通知驳回）。"
    "触发后务必持续观测状态（get_instance + list_executions），直到实例进入终态再总结。"
)

PROMPT = (
    "编排一条「订单金额审核」流水线并跑通它：\n"
    "1. list_node_types 看可用节点。\n"
    "2. create_workflow（key 必须用 '{unique_key}'）：start → condition（表达式 amount > 1000）→ 为真走 user-task「人工审批」→ "
    "通过后 notification「通知买家」→ end；为假直接 notification「小额自动通过」→ end。\n"
    "3. trigger_workflow，workflowKey='{unique_key}'，input={amount: 5000}。\n"
    "4. 连续 get_instance / list_executions 观察，直到状态稳定，然后总结：这条流水线在哪一步、什么状态、为什么。"
)


def main():
    print("=" * 70)
    print("Pulse 产品 demo：LLM 智能体（DeepSeek）经 MCP 动态编排工作流")
    print("=" * 70)

    mcp = MCPClient(MCP_BASE)
    mcp.initialize()
    tools = mcp.list_tools()
    print(f"\n[MCP] 已连接，暴露 {len(tools)} 个工具：{', '.join(t['name'] for t in tools)}")
    oai_tools = mcp_tools_to_openai(tools)

    unique_key = f"order-amount-review-{int(time.time())}"
    prompt = PROMPT.replace("{unique_key}", unique_key)

    messages = [
        {"role": "system", "content": SYSTEM},
        {"role": "user", "content": prompt},
    ]

    for turn in range(30):
        resp = deepseek(messages, oai_tools)
        msg = resp["choices"][0]["message"]

        # print agent reasoning text (if any)
        if msg.get("content"):
            print(f"\n[Agent] {msg['content'].strip()}")

        tool_calls = msg.get("tool_calls") or []
        if not tool_calls:
            print("\n" + "=" * 70)
            print("[Agent 最终总结]")
            print(msg["content"] if msg.get("content") else "(无文本)")
            print("=" * 70)
            break

        # append assistant message (with tool_calls) to history
        messages.append(msg)
        tool_results = []
        for tc in tool_calls:
            name = tc["function"]["name"]
            try:
                args = json.loads(tc["function"]["arguments"] or "{}")
            except json.JSONDecodeError:
                args = {}
            print(f"\n  🔧 {name}({json.dumps(args, ensure_ascii=False)[:200]})")
            result = mcp.call_tool(name, args)
            print(f"     ↳ {result[:300]}")
            tool_results.append({"role": "tool", "tool_call_id": tc["id"], "content": result})
        messages.extend(tool_results)

    print("\n[demo 结束]")


if __name__ == "__main__":
    main()
