"""Sesiones S1 (plan inicial) de cada perfil en cada corrida: ejercicios, series, segundos, % de M y clase CalidadDosis."""
import csv, json, sys, statistics as st
csv.field_size_limit(10**9)
def rows(p): return list(csv.DictReader(open(p)))
out = []
for etiqueta_dir in sys.argv[1:]:
    etiqueta, d = etiqueta_dir.split("=", 1)
    T = f"{d}/tablas"
    cfg = [r for r in rows(f"{T}/calculation_configs.csv") if r["is_active"] in ("t", "true")][0]
    P = json.loads(cfg["params"])["prescription"]
    us = {r["user_id"]: r["id"] for r in rows(f"{d}/usuarios.csv")}
    prof = {r["user_id"]: r for r in rows(f"{T}/user_profiles.csv")}
    planes = [r for r in rows(f"{T}/weekly_training_plans.csv") if r["week_number"] == "1"]
    pw = rows(f"{T}/planned_workouts.csv"); pe = rows(f"{T}/planned_workout_exercises.csv")
    primero = {}
    for p in sorted(planes, key=lambda r: int(r["plan_id"])):
        primero.setdefault(p["user_id"], p)
    for uid, p in primero.items():
        if p["generation_source"] != "AI" or uid not in us: continue
        M = int(prof[uid]["session_minutes"])
        clase = {s["fecha"]: s["clase"] for s in (json.loads(p["planning_policy_trace"] or "{}").get("dosis") or {}).get("sesiones", [])}
        for w in [w for w in pw if w["plan_id"] == p["plan_id"]]:
            ex = [e for e in pe if e["planned_workout_id"] == w["planned_workout_id"]]
            n = len(ex); seg = P["warmup_minutes"] * 60 + max(0, n - 1) * P["transition_seconds"]; ser = 0
            for e in ex:
                s = int(e["planned_sets"]) if e["planned_sets"] else 1; ser += s
                rest = int(e["rest_seconds"]) if e["rest_seconds"] else P["default_rest_seconds"]
                trab = s * int(e["planned_duration_seconds"] or 0) if e["prescription_type"] == "DURATION" else s * int(e["planned_reps"] or 0) * P["seconds_per_rep"]
                seg += trab + max(0, s - 1) * rest
            out.append({"serie": etiqueta, "perfil": us[uid], "fecha": w["scheduled_date"], "M": M, "n": n, "series": ser,
                        "seg": seg, "pct": 100 * seg / (M * 60), "qins": n < 3 or ser < 6, "clase": clase.get(w["scheduled_date"]),
                        "modelo": p["model_name"], "politica": p["planning_policy"]})
json.dump(out, open(sys.argv[0].rsplit("/", 1)[0] + "/s1_todas.json", "w"), indent=0)
for serie in sorted({o["serie"] for o in out}):
    v = [o for o in out if o["serie"] == serie]
    celdas = {o["perfil"] for o in v}; cq = {o["perfil"] for o in v if o["qins"]}
    print(f"{serie:6} modelo={v[0]['modelo']} politica={v[0]['politica']} perfiles={len(celdas)} sesiones={len(v)} "
          f"QINS sesiones={sum(o['qins'] for o in v)} perfiles_QINS={len(cq)} "
          f"ejerc med={st.median(o['n'] for o in v)} min={min(o['n'] for o in v)} series med={st.median(o['series'] for o in v)} "
          f"%M med={st.median(o['pct'] for o in v):.0f} min={min(o['pct'] for o in v):.0f} max={max(o['pct'] for o in v):.0f} "
          f"<70%={sum(o['pct']<70 for o in v)} INSUF={sum(o['clase']=='INSUFICIENTE' for o in v)} desacuerdo_oraculo_backend={sum((o['clase']=='INSUFICIENTE')!=o['qins'] for o in v)}")
