#!/usr/bin/env python3
"""Servidor de IA falso para os testes de ponta a ponta do MandAI.

Responde ao endpoint OpenAI-compatible usado pelo app com um SSE fixo. Nao usa
nenhuma chave real e nao registra o corpo das requisicoes.
"""

import json
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = 8099
CHUNKS = [
    "• Resumo falso do MandAI.",
    "\n• Segundo ponto.",
]


def sse_chunk(text):
    payload = json.dumps({"choices": [{"delta": {"content": text}}]})
    return f"data: {payload}\n\n".encode("utf-8")


class Handler(BaseHTTPRequestHandler):
    def _send_text(self, status, body):
        data = body.encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "text/plain; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        if self.path == "/health":
            self._send_text(200, "ok")
        else:
            self._send_text(404, "not found")

    def do_POST(self):
        length = int(self.headers.get("Content-Length", "0"))
        if length:
            self.rfile.read(length)

        if self.path != "/v1/chat/completions":
            self._send_text(404, "not found")
            return

        print(f"fake-ai: chat completion {self.path}", flush=True)
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream")
        self.send_header("Cache-Control", "no-cache")
        self.send_header("Connection", "close")
        self.end_headers()
        for chunk in CHUNKS:
            self.wfile.write(sse_chunk(chunk))
            self.wfile.flush()
        self.wfile.write(b"data: [DONE]\n\n")
        self.wfile.flush()

    def log_message(self, fmt, *args):
        print(f"fake-ai: {fmt % args}", flush=True)


if __name__ == "__main__":
    server = ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
    print(f"fake-ai: listening on {PORT}", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        sys.exit(0)
