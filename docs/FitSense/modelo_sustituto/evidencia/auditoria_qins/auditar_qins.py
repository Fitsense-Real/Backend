"""Auditoria de las celdas A1/QINS de la etapa 1 (solo lectura de las evidencias)."""
import csv, json, sys, math
csv.field_size_limit(10**9)
R, ORA, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
CELDAS = [("R1_A", "O01"), ("R1_A", "O07"), ("R1_A", "O20"), ("R2_A", "O07"), ("R2_A", "O20"),
          ("R1_B", "O01"), ("R2_B", "O05"), ("R2_B", "O07"), ("R2_B", "O13"), ("R2_B", "O20")]
def rows(p): return list(csv.DictReader(open(p)))
filas, sesiones_json = [], []
for ej, pid in CELDAS:
    grupo = f"{ej}_P" if pid in ("O19", "O20") else f"{ej}_G"
    base = f"{R}/{grupo}"
    T = f"{base}/tablas"
    cfg = [r for r in rows(f"{T}/calculation_configs.csv") if r["is_active"] in ("t", "true")][0]
    P = json.loads(cfg["params"])["prescription"]
    uid = [r["user_id"] for r in rows(f"{base}/usuarios.csv") if r["id"] == pid][0]
    prof = [r for r in rows(f"{T}/user_profiles.csv") if r["user_id"] == uid][0]
    det = [d for d in json.load(open(f"{ORA}/{ej}/detalle.json")) if d.get("id") == pid][0]
    plan_id = str(det["s1"]["plan_id"])
    plan = [r for r in rows(f"{T}/weekly_training_plans.csv") if r["plan_id"] == plan_id][0]
    traza = json.loads(plan["planning_policy_trace"] or "{}")
    clase = {s["fecha"]: s for s in (traza.get("dosis") or {}).get("sesiones", [])}
    exs = {r["exercise_id"]: r for r in rows(f"{T}/exercises.csv")}
    bps = {r["body_part_id"]: r.get("name") or r.get("code") or r.get("name_en") for r in rows(f"{T}/body_parts.csv")}
    gen = [r for r in rows(f"{base}/generacion_ia.csv") if r["id"] == pid]
    a1 = det["checks"]["A1_generacion"]
    M = int(prof["session_minutes"])
    piso = -(-(M * 60 * P["session_minutes_floor_pct"]) // 100)
    for w in sorted([r for r in rows(f"{T}/planned_workouts.csv") if r["plan_id"] == plan_id],
                    key=lambda r: r["scheduled_date"]):
        pe = sorted([r for r in rows(f"{T}/planned_workout_exercises.csv")
                     if r["planned_workout_id"] == w["planned_workout_id"]], key=lambda r: int(r["exercise_order"]))
        n = len(pe); seg = P["warmup_minutes"] * 60 + max(0, n - 1) * P["transition_seconds"]
        detalle_ej, series_tot = [], 0
        for e in pe:
            s = int(e["planned_sets"]) if e["planned_sets"] else 1
            reps = int(e["planned_reps"]) if e["planned_reps"] else None
            dur = int(e["planned_duration_seconds"]) if e["planned_duration_seconds"] else None
            rest = int(e["rest_seconds"]) if e["rest_seconds"] else P["default_rest_seconds"]
            trab = s * (dur or 0) if e["prescription_type"] == "DURATION" else s * (reps or 0) * P["seconds_per_rep"]
            seg += trab + max(0, s - 1) * rest
            series_tot += s
            x = exs.get(e["exercise_id"], {})
            detalle_ej.append({"id": int(e["exercise_id"]), "nombre": x.get("name_es") or x.get("name_en"),
                               "patron": x.get("movement_pattern"), "zona": bps.get(x.get("body_part_id")),
                               "tipo": e["prescription_type"], "series": s, "reps": reps, "seg_trabajo_serie": dur,
                               "descanso_s": rest, "trabajo_s": trab, "descansos_s": max(0, s - 1) * rest})
        fecha = w["scheduled_date"]
        qins = [m for m in a1 if m.startswith(f"S1 {fecha}: QINS")]
        cd = clase.get(fecha, {})
        decl = int(w["expected_duration_minutes"])
        est_min = max(1, math.floor(seg / 60 + 0.5))
        sesiones_json.append({"ejecucion": ej, "perfil": pid, "plan_id": int(plan_id), "fecha": fecha,
                              "enfoque": w["focus_code"], "objetivo": prof["goal_type"], "nivel": prof["fitness_level"],
                              "lugar": prof["training_location"], "dias": prof["days_per_week"], "M": M,
                              "piso_pct": P["session_minutes_floor_pct"], "piso_s": piso, "declarados_min": decl,
                              "estimados_s": seg, "estimados_min": est_min, "pct_de_M": round(100 * seg / (M * 60), 1),
                              "V20_si_aplicara": "PASA" if seg >= piso else f"FALLARIA (faltan {piso - seg} s)",
                              "V20_aplicado": "NO (PLAN-REV-2.0: pisoV20()=false)",
                              "V4": "PASA" if seg <= M * 60 else "FALLA",
                              "V17_desvio_pct": round(abs(decl - est_min) * 100 / est_min, 1),
                              "V5": "PASA" if n >= 2 else "FALLA", "ejercicios": n, "series": series_tot,
                              "calidad_dosis": cd.get("clase"), "ejercicios_trabajo": cd.get("ejercicios_trabajo"),
                              "series_efectivas": cd.get("series_efectivas"),
                              "QINS": qins[0].split(": ", 1)[1] if qins else "—",
                              "intento_publicado": plan["generation_attempts"], "origen": plan["generation_source"],
                              "intentos": [{k: g[k] for k in ("intento", "resultado_proveedor", "rechazada_por_el_backend", "motivos")} for g in gen],
                              "detalle": detalle_ej})
json.dump(sesiones_json, open(f"{OUT}/sesiones_qins.json", "w"), ensure_ascii=False, indent=1)
print(len(sesiones_json), "sesiones;", sum(1 for s in sesiones_json if s["QINS"] != "—"), "con QINS")
