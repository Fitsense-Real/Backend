# SERVIDOR HIBRIDO de la evaluacion pareada reducida de V29 (orden del 24/12/2026).
# Es el replay de servidor_replay.py (sin red, sin coste) con UNA excepcion: un reintento de la GENERACION de la
# semana 1 cuyo prompt lleva un motivo V29 se envia a gpt-5.6-luna REAL, porque esa respuesta no esta grabada y es
# justo lo que se quiere medir (si la IA corrige). Todo lo demas sigue igual que en el replay.
# Salvaguardas: tope duro MAX_REAL de predicciones reales (despues: 503, como un proveedor caido -> motor de reglas);
# solo POST a /v1/models/openai/gpt-5.6-luna/predictions; nunca semanas 2+ ni adaptaciones; el token lo inyecta el
# proxy de la sesion (aqui un marcador); cada prediccion real queda en <registro>/reales.csv con id, tiempos y estado.
# Uso: python3 -I servidor_hibrido.py <ejecucion grabada> <puerto> <registro> <MAX_REAL> <UPSTREAM> [SEMANA1]
import csv, hashlib, json, os, re, sys, threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

run, puerto, reg = sys.argv[1], int(sys.argv[2]), sys.argv[3]
MAX_REAL, UPSTREAM = int(sys.argv[4]), sys.argv[5].rstrip("/")
os.makedirs(os.path.join(reg, "prompts"), exist_ok=True)
SEMANA1 = sys.argv[6] if len(sys.argv) > 6 else "2026-11-02"
# Tope de gasto por COTA (peor caso, como ControlPresupuestoK20): bytes de entrada x 1,10 como tokens a USD 1/M + el tope
# de salida (max_completion_tokens 16000) a USD 6/M. Se reserva ANTES de enviar; si no cabe, 503 sin llamar.
MAX_USD = float(os.environ.get("MAX_USD_REAL", "0"))
gastado = [0.0]


def cota_usd(cuerpo):
    return len(cuerpo) * 1.10 / 1e6 * 1.00 + 16000 * 6.00 / 1e6
MODELO = "/v1/models/openai/gpt-5.6-luna/predictions"
import ssl, time, urllib.request
CTX = ssl.create_default_context(cafile=os.environ.get("CA_BUNDLE") or None)
reales = [0]
rcsv = open(os.path.join(reg, "reales.csv"), "a", newline="")
rw = csv.writer(rcsv)
if rcsv.tell() == 0:
    rw.writerow(["n", "id_real", "estado", "predict_time_s", "total_time_s", "espera_s", "sha256_prompt", "error", "cota_usd_acumulada"])


# Codigos cuyo rechazo se reenvia a Luna real (por omision solo V29; la validacion conjunta usa "V28:,V29:").
CODIGOS = [c for c in os.environ.get("CODIGOS_REENVIO", "V29:").split(",") if c]


def es_reintento_v29_semana1(prompt):
    return (any(c in prompt for c in CODIGOS) and "INTENTO ANTERIOR RECHAZADO" in prompt
            and ('"week_start_date":"%s"' % SEMANA1) in prompt)


def prediccion_real(cuerpo, k, sha):
    """POST real y sondeo hasta el final. Devuelve (salida, id, error). Nunca reintenta: un fallo es un fallo."""
    t0 = time.time()
    cab = {"Authorization": "Bearer r8_marcador_lo_reemplaza_el_proxy", "Content-Type": "application/json",
           "User-Agent": "fitsense-evaluacion/1.0"}  # el agente por omision de urllib lo rechaza Cloudflare (1010)
    try:
        r = urllib.request.urlopen(urllib.request.Request(UPSTREAM + MODELO, data=cuerpo, headers=cab, method="POST"),
                                   context=CTX, timeout=60)
        p = json.loads(r.read())
        while p.get("status") not in ("succeeded", "failed", "canceled"):
            if time.time() - t0 > 900:
                break
            time.sleep(3)
            g = urllib.request.urlopen(urllib.request.Request(p["urls"]["get"], headers=cab), context=CTX, timeout=60)
            p = json.loads(g.read())
        m = p.get("metrics") or {}
        rw.writerow([k, p.get("id"), p.get("status"), m.get("predict_time"), m.get("total_time"),
                     round(time.time() - t0, 1), sha, (p.get("error") or "")[:200], round(gastado[0], 4)])
        rcsv.flush()
        json.dump(p, open(os.path.join(reg, "real_%03d_%s.json" % (k, p.get("id"))), "w"))
        return (p.get("output") if p.get("status") == "succeeded" else None), p.get("id"), p.get("error")
    except Exception as e:  # noqa: BLE001 - se registra y se trata como proveedor caido
        rw.writerow([k, "", "ERROR_TRANSPORTE", "", "", round(time.time() - t0, 1), sha, repr(e)[:200], round(gastado[0], 4)])
        rcsv.flush()
        return None, "", repr(e)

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
        if g is None and es_reintento_v29_semana1(prompt):
            with cerrojo:
                cota = cota_usd(cuerpo)
                permitido = reales[0] < MAX_REAL and gastado[0] + cota <= MAX_USD + 1e-9
                if permitido:
                    reales[0] += 1
                    gastado[0] += cota
            if not permitido:
                self.anotar(k, "POST", self.path, "TOPE_REAL_AGOTADO", "", "", sha, v28)
                return self.enviar(503, {"detail": "tope de predicciones reales agotado"})
            salida, rid, err = prediccion_real(cuerpo, k, sha)
            if salida is None:
                self.anotar(k, "POST", self.path, "REAL_FALLIDA", "", rid, sha, v28)
                return self.enviar(503, {"detail": "prediccion real fallida"})
            g, tipo, origen = {"model": "openai/gpt-5.6-luna"}, "REAL", rid
        elif g is not None:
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


print("HIBRIDO max_real", MAX_REAL, "max_usd", MAX_USD, "codigos", CODIGOS, "upstream", UPSTREAM, "REPLAY", run, "predicciones_grabadas", len(grabadas), "continuaciones", len(siguiente), "puerto", puerto, flush=True)
ThreadingHTTPServer(("127.0.0.1", puerto), H).serve_forever()
