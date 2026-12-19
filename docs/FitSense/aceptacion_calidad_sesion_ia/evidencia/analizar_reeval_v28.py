# Analisis de la reevaluacion de V28 (o de su simulacro). Solo lee evidencias: no llama a nada.
# Uso: python3 -I analizar_reeval_v28.py <carpeta R de la reevaluacion> <salida .json>
# Por cada generacion de semana 1 (perfil x ejecucion):
#   - origen publicado (IA / motor de reglas), intentos y motivos V28 por intento;
#   - si hubo V28 y la IA acabo publicando: CORREGIDA; si publico el motor de reglas: RESPALDO;
#   - INFLADO: en una sesion senalada por V28, un ejercicio que ya estaba sube series, repeticiones, segundos o descanso
#     en la propuesta aceptada (la orden prohibe aumentar el volumen artificialmente para pasar el criterio);
#   - sesiones INSUFICIENTE publicadas desde la IA (debe ser 0 con ENFORCE) y en total.
import csv, glob, json, os, re, sys
csv.field_size_limit(10**9)
R, OUT = sys.argv[1], sys.argv[2]


def rows(p):
    return list(csv.DictReader(open(p))) if os.path.exists(p) else []


def propuesta_en(prompt_path):
    if not os.path.exists(prompt_path):
        return None
    p = open(prompt_path).read()
    m = re.search(r"Esta fue tu propuesta anterior:\n(.*?)\n\nEl backend la rechazo", p, re.S)
    try:
        return json.loads(m.group(1)) if m else None
    except ValueError:
        return None


def dosis(e):
    return [e.get("planned_sets"), e.get("planned_reps"), e.get("planned_duration_seconds"), e.get("rest_seconds")]


def mayor(a, b):
    return any(y is not None and x is not None and y > x for x, y in zip(a, b))


res, tot = [], {"generaciones": 0, "con_v28": 0, "corregidas_ia": 0, "respaldo": 0, "infladas": 0,
                "insuficientes_ia": 0, "insuficientes_total": 0, "llamadas": 0}
for base in sorted(d for d in glob.glob(R + "/R*_*_*") if os.path.isdir(d) and os.path.exists(d + "/usuarios.csv")):
    T = base + "/tablas"
    gen = rows(base + "/generacion_ia.csv")
    pe, pw, wp = rows(T + "/planned_workout_exercises.csv"), rows(T + "/planned_workouts.csv"), rows(T + "/weekly_training_plans.csv")
    tot["llamadas"] += len(rows(base + "/predicciones_metricas.csv"))
    for u in rows(base + "/usuarios.csv"):
        pid, uid = u["id"], u["user_id"]
        planes = sorted((p for p in wp if p["user_id"] == uid and p["week_number"] == "1"), key=lambda p: int(p["plan_id"]))
        if not planes:
            continue
        plan = planes[0]
        traza = json.loads(plan["planning_policy_trace"] or "{}")
        clases = {s["fecha"]: s["clase"] for s in (traza.get("dosis") or {}).get("sesiones", [])}
        ints = [r for r in gen if r["id"] == pid]
        v28 = {r["intento"]: re.findall(r"V28: el entrenamiento del (\S+) tiene", r["motivos"]) for r in ints}
        origen = plan["generation_source"]
        con_v28 = any(v28.values())
        # Inflado: ultima propuesta rechazada con V28 frente a lo publicado, en las fechas senaladas.
        inflado = []
        if con_v28 and origen == "AI":
            k = max(int(i) for i, f in v28.items() if f)
            antes = propuesta_en(f"{base}/prompts/{pid}_generacion_i{k + 1}.txt")
            publicadas = {w["scheduled_date"]: w for w in pw if w["plan_id"] == plan["plan_id"]}
            for fecha in v28[str(k)]:
                w_antes = next((w for w in (antes or {}).get("workouts", []) if w.get("scheduled_date") == fecha), None)
                w_pub = publicadas.get(fecha)
                if not w_antes or not w_pub:
                    continue
                pub = {r["exercise_id"]: [int(r[c]) if r[c] else None for c in
                                          ("planned_sets", "planned_reps", "planned_duration_seconds", "rest_seconds")]
                       for r in pe if r["planned_workout_id"] == w_pub["planned_workout_id"]}
                for e in w_antes.get("exercises", []):
                    a = dosis(e)
                    b = pub.get(str(e.get("exercise_id")))
                    if b and mayor(a, b):
                        inflado.append({"fecha": fecha, "exercise_id": e.get("exercise_id"), "antes": a, "publicado": b})
        ins = sum(1 for c in clases.values() if c == "INSUFICIENTE")
        fila = {"ejecucion": os.path.basename(base), "perfil": pid, "origen": origen,
                "intentos": plan["generation_attempts"], "v28_por_intento": v28,
                "desenlace": ("CORREGIDA" if origen == "AI" else "RESPALDO") if con_v28 else ("IA" if origen == "AI" else origen),
                "insuficientes_publicadas": ins, "inflado": inflado}
        res.append(fila)
        tot["generaciones"] += 1
        tot["con_v28"] += con_v28
        tot["corregidas_ia"] += con_v28 and origen == "AI"
        tot["respaldo"] += con_v28 and origen != "AI"
        tot["infladas"] += bool(inflado)
        tot["insuficientes_total"] += ins
        tot["insuficientes_ia"] += ins if origen == "AI" else 0
json.dump({"totales": tot, "generaciones": res}, open(OUT, "w"), ensure_ascii=False, indent=1)
print(json.dumps(tot))
for f in res:
    if f["desenlace"] != "IA" or f["inflado"] or f["insuficientes_publicadas"]:
        print(f["ejecucion"], f["perfil"], f["desenlace"], "int", f["intentos"],
              {k: len(v) for k, v in f["v28_por_intento"].items()}, "INSUF", f["insuficientes_publicadas"],
              "INFLADO" if f["inflado"] else "")
