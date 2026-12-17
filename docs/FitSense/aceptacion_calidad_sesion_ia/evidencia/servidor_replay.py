# Servidor local que REPRODUCE las predicciones grabadas de la etapa 1 (gpt-5.6-luna) sin red y sin coste.
#
# Uso: python3 -I servidor_replay.py <carpeta de una ejecucion de la etapa 1> <puerto> <carpeta de registro>
#
# Imita lo que el backend y el arnes K20 usan de la API de Replicate:
#   POST /v1/models/<owner>/<modelo>/predictions   -> prediccion "succeeded" con el output grabado
#   GET  /v1/predictions/<id>                        -> la misma prediccion
#   POST /v1/predictions/<id>/cancel                 -> 200
#   GET  /v1/account                                 -> 200
# Emparejamiento del prompt (input.prompt), por este orden:
#   EXACTO          el prompt coincide byte a byte con uno grabado: se devuelve su output.
#   EQUIVALENTE_ORDEN el mismo contenido salvo el orden de las listas del JSON (available_exercises sale de la base
#                   sin orden estable): se devuelve el output grabado de ese prompt.
#   CONTINUACION_GRABADA un reintento no grabado cuya propuesta anterior es la salida grabada del intento k de una
#                   generacion: se devuelve la del intento k+1 (lo que el modelo respondio a su reintento real).
#   REPITE_ANTERIOR un reintento ("INTENTO ANTERIOR RECHAZADO") que no se grabo (lo provoca V28): se devuelve la misma
#                   propuesta rechazada, tal cual. Es lo mas desfavorable (la IA no corrige): el reintento vuelve a
#                   rechazarse y, tras 3 intentos, publica el motor de reglas. Que la IA real corrija o no solo lo dira
#                   la reevaluacion pagada.
#   NO_GRABADA      cualquier otro prompt: 503. El backend lo trata como proveedor no disponible.
# Cada peticion queda en <registro>/peticiones.csv y su prompt en <registro>/prompts/.
import csv, hashlib, json, os, re, sys, threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

run, puerto, reg = sys.argv[1], int(sys.argv[2]), sys.argv[3]
os.makedirs(os.path.join(reg, "prompts"), exist_ok=True)

def canonico(prompt):
    # Mismo contenido con otro ORDEN en las listas del JSON (p. ej. available_exercises sale de la base sin orden
    # estable): cada linea que es un objeto JSON se reescribe con las listas ordenadas. El texto no JSON, tal cual.
    def orden(x):
        if isinstance(x, dict):
            return {k: orden(v) for k, v in x.items()}
        if isinstance(x, list):
            return sorted((orden(e) for e in x), key=lambda e: json.dumps(e, sort_keys=True, ensure_ascii=False))
        return x
    lineas = []
    for l in prompt.split("\n"):
        t = l.strip()
        if t.startswith("{") and t.endswith("}"):
            try:
                l = json.dumps(orden(json.loads(t)), sort_keys=True, ensure_ascii=False)
            except ValueError:
                pass
        lineas.append(l)
    return hashlib.sha256("\n".join(lineas).encode()).hexdigest()


grabadas, equivalentes = {}, {}  # sha256(prompt) y sha256(canonico) -> prediccion grabada
for f in sorted(os.listdir(os.path.join(run, "inputs_replicate"))):
    d = json.load(open(os.path.join(run, "inputs_replicate", f)))
    p = (d.get("input") or {}).get("prompt")
    if p and d.get("status") == "succeeded":
        grabadas[hashlib.sha256(p.encode()).hexdigest()] = d
        equivalentes[canonico(p)] = d

def texto(salida):
    return "".join(salida) if isinstance(salida, list) else (salida or "")


def clave_json(t):
    try:
        return json.dumps(json.loads(t), sort_keys=True, ensure_ascii=False)
    except (ValueError, TypeError):
        return (t or "").strip()


# Continuacion grabada: si un reintento lleva como "propuesta anterior" la salida grabada del intento k de una
# generacion, la del intento k+1 de esa misma generacion es lo que el modelo respondio de verdad a un reintento suyo.
siguiente = {}
met = os.path.join(run, "predicciones_metricas.csv")
if os.path.exists(met):
    por_id = {d.get("id"): d for d in grabadas.values()}
    filas = [r for r in csv.DictReader(open(met)) if r.get("prediction_id") in por_id]
    for r in filas:
        sig = [x for x in filas if x["etiqueta"] == r["etiqueta"] and int(x["intento"]) == int(r["intento"]) + 1]
        if sig:
            siguiente[clave_json(texto(por_id[r["prediction_id"]].get("output")))] = por_id[sig[0]["prediction_id"]]

servidas, n, cerrojo = {}, [0], threading.Lock()
csvf = open(os.path.join(reg, "peticiones.csv"), "a", newline="")
w = csv.writer(csvf)
if csvf.tell() == 0:
    w.writerow(["n", "metodo", "ruta", "emparejamiento", "id_servido", "id_grabado", "sha256_prompt", "v28_en_prompt"])


def anterior(prompt):
    m = re.search(r"Esta fue tu propuesta anterior:\n(.*?)\n\nEl backend la rechazo", prompt, re.S)
    return m.group(1).strip() if m else None


class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def enviar(self, codigo, cuerpo):
        b = json.dumps(cuerpo).encode()
        self.send_response(codigo)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def leer_cuerpo(self):
        # El RestClient del backend puede enviar el cuerpo por trozos (Transfer-Encoding: chunked), sin Content-Length.
        if "chunked" in (self.headers.get("Transfer-Encoding") or "").lower():
            partes = []
            while True:
                tam = int(self.rfile.readline().split(b";")[0].strip() or b"0", 16)
                if tam == 0:
                    while self.rfile.readline() not in (b"\r\n", b"\n", b""):
                        pass
                    return b"".join(partes)
                partes.append(self.rfile.read(tam))
                self.rfile.readline()
        largo = int(self.headers.get("Content-Length") or 0)
        return self.rfile.read(largo) if largo else b""

    def anotar(self, *fila):
        with cerrojo:
            w.writerow(fila)
            csvf.flush()

    def do_GET(self):
        m = re.match(r"^/v1/predictions/([A-Za-z0-9]+)$", self.path)
        if self.path == "/v1/account":
            self.anotar("-", "GET", self.path, "CUENTA", "", "", "", "")
            return self.enviar(200, {"type": "replay-local", "username": "replay"})
        if m and m.group(1) in servidas:
            return self.enviar(200, servidas[m.group(1)])
        self.anotar("-", "GET", self.path, "DESCONOCIDA", "", "", "", "")
        self.enviar(404, {"detail": "no encontrada (replay local)"})

    def do_POST(self):
        cuerpo = self.leer_cuerpo()
        if re.match(r"^/v1/predictions/[A-Za-z0-9]+/cancel$", self.path):
            return self.enviar(200, {"status": "canceled"})
        if not re.match(r"^/v1/models/[^/]+/[^/]+/predictions/?$", self.path):
            self.anotar("-", "POST", self.path, "RUTA_DESCONOCIDA", "", "", "", "")
            return self.enviar(404, {"detail": "ruta desconocida"})
        prompt = (json.loads(cuerpo or b"{}").get("input") or {}).get("prompt") or ""
        sha = hashlib.sha256(prompt.encode()).hexdigest()
        with cerrojo:
            n[0] += 1
            k = n[0]
        open(os.path.join(reg, "prompts", "%03d_%s.txt" % (k, sha[:12])), "w").write(prompt)
        v28 = "V28:" in prompt
        g = grabadas.get(sha)
        tipo = "EXACTO"
        if g is None:
            g = equivalentes.get(canonico(prompt))
            tipo = "EQUIVALENTE_ORDEN"
        if g is not None:
            salida, origen = g.get("output"), g.get("id")
        elif "INTENTO ANTERIOR RECHAZADO" in prompt and anterior(prompt) \
                and clave_json(anterior(prompt)) in siguiente:
            g = siguiente[clave_json(anterior(prompt))]
            tipo, salida, origen = "CONTINUACION_GRABADA", g.get("output"), g.get("id")
        elif "INTENTO ANTERIOR RECHAZADO" in prompt and anterior(prompt):
            tipo, salida, origen = "REPITE_ANTERIOR", anterior(prompt), ""
        else:
            self.anotar(k, "POST", self.path, "NO_GRABADA", "", "", sha, v28)
            return self.enviar(503, {"detail": "prompt no grabado (replay local)"})
        pid = "rp%04d%s" % (k, re.sub(r"[^a-z0-9]", "", (origen or "anterior"))[:16])
        base = "http://127.0.0.1:%d" % puerto
        pred = {"id": pid, "model": (g or {}).get("model", "replay"), "version": "replay", "status": "succeeded",
                "output": salida, "error": None, "logs": "",
                "metrics": {"predict_time": 0.01, "total_time": 0.01},
                "urls": {"get": base + "/v1/predictions/" + pid, "cancel": base + "/v1/predictions/" + pid + "/cancel"}}
        servidas[pid] = pred
        self.anotar(k, "POST", self.path, tipo, pid, origen, sha, v28)
        self.enviar(201, pred)


print("REPLAY", run, "predicciones_grabadas", len(grabadas), "continuaciones", len(siguiente), "puerto", puerto, flush=True)
ThreadingHTTPServer(("127.0.0.1", puerto), H).serve_forever()
