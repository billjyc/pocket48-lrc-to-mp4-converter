#!/usr/bin/env python3
"""Local zero-paid TLS termination proxy for G4-C integration testing."""
import http.client
import http.server
import json
import ssl
import time
from pathlib import Path

BACKEND = ("127.0.0.1", 18771)
CERT = "/tmp/p48-g4/tls/cert.pem"
KEY = "/tmp/p48-g4/tls/key.pem"
LOG = Path("/tmp/p48-g4b-final-gate/logs/https-proxy.log")


def log(method, path, status):
    clean = path.split("?", 1)[0]
    line = json.dumps(
        {
            "ts": time.strftime("%Y-%m-%dT%H:%M:%S%z"),
            "method": method,
            "path": clean,
            "status": status,
        },
        ensure_ascii=False,
    )
    with LOG.open("a", encoding="utf-8") as fh:
        fh.write(line + "\n")


class Handler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        return

    def _proxy(self):
        length = int(self.headers.get("Content-Length") or 0)
        body = self.rfile.read(length) if length else b""
        headers = {}
        for key, value in self.headers.items():
            lk = key.lower()
            if lk in (
                "host",
                "connection",
                "content-length",
                "transfer-encoding",
                "x-forwarded-proto",
                "x-forwarded-host",
                "x-forwarded-for",
                "forwarded",
            ):
                continue
            headers[key] = value
        headers["Host"] = self.headers.get("Host") or "127.0.0.1"
        headers["X-Forwarded-Proto"] = "https"
        headers["X-Forwarded-For"] = "127.0.0.1"
        if body or self.command in ("POST", "PUT", "PATCH"):
            headers["Content-Length"] = str(len(body))
        try:
            conn = http.client.HTTPConnection(*BACKEND, timeout=30)
            conn.request(self.command, self.path, body=body or None, headers=headers)
            response = conn.getresponse()
            data = response.read()
            log(self.command, self.path, response.status)
            self.send_response(response.status)
            for key, value in response.getheaders():
                if key.lower() in (
                    "transfer-encoding",
                    "connection",
                    "content-length",
                    "server",
                    "date",
                ):
                    continue
                self.send_header(key, value)
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            if data:
                self.wfile.write(data)
            conn.close()
        except Exception:
            log(self.command, self.path, 502)
            payload = b'{"error":{"code":"proxy_unavailable","message":"backend unavailable"}}'
            self.send_response(502)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(payload)))
            self.end_headers()
            self.wfile.write(payload)

    do_GET = _proxy
    do_POST = _proxy
    do_DELETE = _proxy
    do_PUT = _proxy
    do_PATCH = _proxy


if __name__ == "__main__":
    LOG.parent.mkdir(parents=True, exist_ok=True)
    server = http.server.ThreadingHTTPServer(("127.0.0.1", 18770), Handler)
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.minimum_version = ssl.TLSVersion.TLSv1_2
    ctx.load_cert_chain(CERT, KEY)
    server.socket = ctx.wrap_socket(server.socket, server_side=True)
    server.serve_forever()
