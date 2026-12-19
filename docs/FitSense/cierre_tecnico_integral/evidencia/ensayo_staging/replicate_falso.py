#!/usr/bin/env python3
"""Replicate FALSO para el ensayo local de staging: nunca sale a la red ni factura.

Uso: python3 -I replicate_falso.py PUERTO MODO REGISTRO
  MODO=retirado  -> 404 en GET /v1/models/... y en POST .../predictions (simula la retirada de un modelo)
  MODO=disponible -> 200 en GET /v1/models/... y 404 en POST (la sonda no alerta; la generacion cae al motor de reglas)
Cada peticion se anota en REGISTRO (metodo, ruta, codigo); el cuerpo no se guarda.
"""
import http.server, json, sys

PUERTO, MODO, REGISTRO = int(sys.argv[1]), sys.argv[2], sys.argv[3]


class Manejador(http.server.BaseHTTPRequestHandler):
    def _responder(self, codigo, cuerpo):
        datos = json.dumps(cuerpo).encode()
        self.send_response(codigo)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(datos)))
        self.end_headers()
        self.wfile.write(datos)
        with open(REGISTRO, "a") as f:
            f.write(f"{self.command} {self.path} {codigo}\n")

    def do_GET(self):
        if self.path.startswith("/v1/models/") and MODO == "disponible":
            self._responder(200, {"owner": "openai", "name": "gpt-5.6-luna", "latest_version": {"id": "ensayo"}})
        else:
            self._responder(404, {"title": "Not found", "detail": "modelo no disponible (ensayo)", "status": 404})

    def do_POST(self):
        # El cliente HTTP del backend puede enviar el cuerpo "chunked": hay que leerlo entero antes de responder.
        if "chunked" in (self.headers.get("Transfer-Encoding", "") or "").lower():
            while True:
                tam = int(self.rfile.readline().strip().split(b";")[0] or b"0", 16)
                self.rfile.read(tam + 2) if tam else self.rfile.readline()
                if not tam:
                    break
        else:
            self.rfile.read(int(self.headers.get("Content-Length", "0") or 0))
        self._responder(404, {"title": "Not found", "detail": "modelo no disponible (ensayo)", "status": 404})

    def log_message(self, *a):
        pass


http.server.ThreadingHTTPServer(("127.0.0.1", PUERTO), Manejador).serve_forever()
