#!/usr/bin/env python3
"""Zero-dependency CORS bridge proxy for testing 3Play V2 HTML Remote in desktop browsers."""
import http.server
import urllib.request
import urllib.parse
import urllib.error

PORT = 8787

class ProxyHandler(http.server.BaseHTTPRequestHandler):
    def _cors(self):
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type, Accept")

    def do_OPTIONS(self):
        self.send_response(204)
        self._cors()
        self.end_headers()

    def _forward(self, method):
        parsed = urllib.parse.urlparse(self.path)
        if parsed.path != "/proxy":
            self.send_response(404)
            self._cors()
            self.end_headers()
            self.wfile.write(b"Use /proxy?url=http://<stb_ip>:8080/Api/...")
            return
        qs = urllib.parse.parse_qs(parsed.query)
        target = qs.get("url", [""])[0]
        if not (target.startswith("http://") or target.startswith("https://")):
            self.send_response(400)
            self._cors()
            self.end_headers()
            self.wfile.write(b"Invalid target url")
            return
        length = int(self.headers.get("Content-Length", "0"))
        body = self.rfile.read(length) if length > 0 else None
        req = urllib.request.Request(target, data=body, method=method)
        ct = self.headers.get("Content-Type")
        if ct:
            req.add_header("Content-Type", ct)
        try:
            with urllib.request.urlopen(req, timeout=8) as resp:
                data = resp.read()
                self.send_response(resp.status)
                self._cors()
                self.send_header("Content-Type", resp.headers.get("Content-Type", "application/json"))
                self.end_headers()
                self.wfile.write(data)
        except urllib.error.HTTPError as e:
            data = e.read()
            self.send_response(e.code)
            self._cors()
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.end_headers()
            self.wfile.write(data)
        except Exception as e:
            self.send_response(502)
            self._cors()
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.end_headers()
            self.wfile.write(str(e).encode("utf-8"))

    def do_GET(self):
        self._forward("GET")

    def do_POST(self):
        self._forward("POST")

    def do_PUT(self):
        self._forward("PUT")

if __name__ == "__main__":
    print(f"3Play V2 CORS Bridge Proxy listening on http://127.0.0.1:{PORT}/proxy?url=")
    http.server.ThreadingHTTPServer(("127.0.0.1", PORT), ProxyHandler).serve_forever()
