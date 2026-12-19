# Lee los prediction_id de una ejecucion y guarda el input REAL que Replicate conserva 1 h (GET gratuito).
# Escribe privacidad_inputs.csv con apariciones de textos libres prohibidos y metadatos (modelo, estado, metrics).
import csv, json, os, sys, subprocess
run = sys.argv[1]
out = os.path.join(run, "inputs_replicate"); os.makedirs(out, exist_ok=True)
BUSCAR = ["goal_text", "health_notes", "Evaluacion K20", "Sintetico", "@pruebas.invalid", "k20-", "notas_salud"]
f = os.path.join(run, "predicciones_metricas.csv")
filas = list(csv.DictReader(open(f))) if os.path.exists(f) else []
res = []
for r in filas:
    pid = r.get("prediction_id", "").strip()
    if not pid or pid == "-":
        continue
    raw = subprocess.run(["curl", "-sS", "https://api.replicate.com/v1/predictions/" + pid], capture_output=True, text=True).stdout
    try:
        d = json.loads(raw)
    except Exception:
        res.append({"etiqueta": r["etiqueta"], "prediction_id": pid, "estado_lectura": "ERROR_LECTURA"}); continue
    open(os.path.join(out, pid + ".json"), "w").write(raw)
    inp = d.get("input") or {}
    blob = json.dumps(inp, ensure_ascii=False)
    fila = {"etiqueta": r["etiqueta"], "tipo": r["tipo"], "intento": r["intento"], "prediction_id": pid,
            "modelo": d.get("model"), "status": d.get("status"), "predict_time": (d.get("metrics") or {}).get("predict_time"),
            "input_disponible": bool(inp), "reasoning_effort": inp.get("reasoning_effort"),
            "max_completion_tokens": inp.get("max_completion_tokens"), "verbosity": inp.get("verbosity")}
    for b in BUSCAR:
        fila["n_" + b] = blob.count(b) if inp else ""
    res.append(fila)
cols = sorted({k for x in res for k in x}, key=lambda k: (k not in ("etiqueta","tipo","intento","prediction_id"), k))
with open(os.path.join(run, "privacidad_inputs.csv"), "w", newline="") as fo:
    w = csv.DictWriter(fo, fieldnames=cols); w.writeheader(); w.writerows(res)
print("CAPTURA", run, "predicciones", len(res), "con_input", sum(1 for x in res if x.get("input_disponible")))
