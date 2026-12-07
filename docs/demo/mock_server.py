"""本地 mock HTTP server，供 engine_demo.py 的 webhook 场景（场景 8）使用。

监听 http://127.0.0.1:8999，对 POST/GET 返回 200 + JSON（echo 请求体）。

用法：
    python3 docs/demo/mock_server.py &
"""
import json
from http.server import HTTPServer, BaseHTTPRequestHandler


class Handler(BaseHTTPRequestHandler):
    def _respond(self, method):
        length = int(self.headers.get("Content-Length", 0))
        body = self.rfile.read(length).decode() if length else ""
        print(f"[mock] {method} {self.path} body={body[:200]}", flush=True)
        resp = json.dumps({"ok": True, "echo": body, "method": method}).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(resp)))
        self.end_headers()
        self.wfile.write(resp)

    def do_POST(self):
        self._respond("POST")

    def do_GET(self):
        self._respond("GET")

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    print("[mock] listening on http://127.0.0.1:8999", flush=True)
    HTTPServer(("127.0.0.1", 8999), Handler).serve_forever()
