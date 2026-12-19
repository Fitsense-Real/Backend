# Compara el plan de la semana 1 (el generado: el primero de la semana 1 de cada usuario) entre una ejecucion grabada
# de la etapa 1 y su reproduccion local. Uso: python3 -I comparar_replay.py <grabada> <reproduccion k20> <perfiles> <salida.json>
import csv, json, sys
csv.field_size_limit(10**9)
G, Rr, perfiles, salida = sys.argv[1], sys.argv[2], sys.argv[3].split(","), sys.argv[4]


def rows(p):
    return list(csv.DictReader(open(p)))


def plan_s1(base, pid):
    T = base + "/tablas"
    uid = [r["user_id"] for r in rows(base + "/usuarios.csv") if r["id"] == pid][0]
    planes = sorted((r for r in rows(T + "/weekly_training_plans.csv")
                     if r["user_id"] == uid and r["week_number"] == "1"), key=lambda r: int(r["plan_id"]))
    p = planes[0]
    traza = json.loads(p["planning_policy_trace"] or "{}")
    clases = {s["fecha"]: s for s in (traza.get("dosis") or {}).get("sesiones", [])}
    ws = sorted((r for r in rows(T + "/planned_workouts.csv") if r["plan_id"] == p["plan_id"]),
                key=lambda r: r["scheduled_date"])
    pe = rows(T + "/planned_workout_exercises.csv")
    sesiones = []
    for w in ws:
        ej = [[r["exercise_id"], r["prescription_type"], r["planned_sets"], r["planned_reps"],
               r["planned_duration_seconds"], r["rest_seconds"]]
              for r in sorted((r for r in pe if r["planned_workout_id"] == w["planned_workout_id"]),
                              key=lambda r: int(r["exercise_order"]))]
        c = clases.get(w["scheduled_date"], {})
        sesiones.append({"fecha": w["scheduled_date"], "enfoque": w["focus_code"],
                         "minutos": w["expected_duration_minutes"], "ejercicios": ej,
                         "clase": c.get("clase"), "ejercicios_trabajo": c.get("ejercicios_trabajo"),
                         "series_efectivas": c.get("series_efectivas")})
    gen = [r for r in rows(base + "/generacion_ia.csv") if r["id"] == pid]
    return {"origen": p["generation_source"], "intentos": p["generation_attempts"],
            "politica": p["planning_policy"], "sesiones": sesiones,
            "intentos_ia": [{k: r[k] for k in ("intento", "resultado_proveedor", "rechazada_por_el_backend", "motivos")}
                            for r in gen]}


res = {}
for pid in perfiles:
    a, b = plan_s1(G, pid), plan_s1(Rr, pid)
    igual = {k: a[k] == b[k] for k in ("origen", "intentos", "politica", "sesiones")}
    res[pid] = {"identico": all(igual.values()), "campos": igual, "grabado": a, "reproducido": b}
    ins_a = sum(1 for s in a["sesiones"] if s["clase"] == "INSUFICIENTE")
    ins_b = sum(1 for s in b["sesiones"] if s["clase"] == "INSUFICIENTE")
    print(pid, "IDENTICO" if res[pid]["identico"] else "DISTINTO " + str(igual),
          "| grabado", a["origen"], "int", a["intentos"], "INSUF", ins_a,
          "| reproducido", b["origen"], "int", b["intentos"], "INSUF", ins_b)
json.dump(res, open(salida, "w"), ensure_ascii=False, indent=1)
