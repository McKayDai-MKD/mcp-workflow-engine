"""最小 stdio MCP server，供 mcp-tool 节点 demo（engine_demo.py 场景 10）调用。

暴露一个 `echo` 工具：接收 message，返回 "echo: <message>"。

协议：JSON-RPC 2.0 over stdio，每行一个 JSON 消息（与 MCP Java SDK 的 StdioClientTransport 兼容）。

executor 启动时通过环境变量注册此 server（见 McpServerRegistration.kt）：
  PULSE_DEMO_MCP_NAME=echo-demo PULSE_DEMO_MCP_COMMAND=python3 PULSE_DEMO_MCP_ARGS=docs/demo/demo_mcp_server.py
"""
import json
import sys


def send(obj):
    sys.stdout.write(json.dumps(obj, ensure_ascii=False) + "\n")
    sys.stdout.flush()


def main():
    for line in sys.stdin:
        line = line.strip()
        if not line:
            continue
        try:
            msg = json.loads(line)
        except json.JSONDecodeError:
            continue
        method = msg.get("method")
        rid = msg.get("id")

        if method == "initialize":
            send({"jsonrpc": "2.0", "id": rid, "result": {
                "protocolVersion": "2025-06-18",
                "capabilities": {"tools": {}},
                "serverInfo": {"name": "echo-demo", "version": "1.0.0"},
            }})
        elif method == "notifications/initialized":
            pass  # 无响应
        elif method == "tools/list":
            send({"jsonrpc": "2.0", "id": rid, "result": {"tools": [
                {"name": "echo", "description": "Echo back the message",
                 "inputSchema": {"type": "object", "properties": {"message": {"type": "string"}}}},
            ]}})
        elif method == "tools/call":
            params = msg.get("params", {})
            args = params.get("arguments", {})
            text = f"echo: {args.get('message', '')}"
            send({"jsonrpc": "2.0", "id": rid, "result": {
                "content": [{"type": "text", "text": text}],
            }})
        elif method == "ping":
            send({"jsonrpc": "2.0", "id": rid, "result": {}})


if __name__ == "__main__":
    main()
