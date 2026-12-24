# Upstream FALSO para la prueba en seco del servidor hibrido: emula POST/GET de Replicate y responde con la propuesta
# anterior del prompt (el peor caso: la IA no corrige). Sin red ni coste. Uso: python3 -I upstream_falso.py <puerto>
import json, re, sys, threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
puerto = int(sys.argv[1]); preds = {}; n = [0]; c = threading.Lock()
class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def env(self, code, d):
        b = json.dumps(d).encode(); self.send_response(code); self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
    def do_POST(self):
        cuerpo = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        prompt = (json.loads(cuerpo or b"{}").get("input") or {}).get("prompt") or ""
        m = re.search(r"Esta fue tu propuesta anterior:\n(.*?)\n\nEl backend la rechazo", prompt, re.S)
        with c: n[0] += 1; pid = "falso%03d" % n[0]
        base = "http://127.0.0.1:%d" % puerto
        preds[pid] = {"id": pid, "status": "succeeded", "output": m.group(1).strip() if m else "{}",
                      "metrics": {"predict_time": 1.0, "total_time": 1.1}, "urls": {"get": base + "/v1/predictions/" + pid}}
        self.env(201, {"id": pid, "status": "starting", "urls": {"get": base + "/v1/predictions/" + pid}})
    def do_GET(self):
        pid = self.path.rsplit("/", 1)[-1]
        self.env(200, preds.get(pid, {"status": "failed", "error": "no existe"}))
ThreadingHTTPServer(("127.0.0.1", puerto), H).serve_forever()
