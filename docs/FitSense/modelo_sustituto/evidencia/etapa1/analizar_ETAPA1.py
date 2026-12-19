# Analisis de la etapa 1 (pareada PR-1.7 vs PR-1.8, gpt-5.6-luna). Solo lee las salidas del arnes y del oraculo v1.4.
# Uso: python3 -I analizar_ETAPA1.py R ORACULO_DIR GRA_DIR G5M_SCRIPT
import csv, json, os, re, sys, statistics, importlib.util
from collections import Counter, defaultdict
R, ORA, GRA, G5M = sys.argv[1:5]
spec = importlib.util.spec_from_file_location("g5m", G5M); g5m = importlib.util.module_from_spec(spec); spec.loader.exec_module(g5m)
g5m.TE, g5m.TS = 1.00, 6.00   # tarifas oficiales de luna en Replicate
gra_dirs = sorted(os.path.join(GRA, d, d) for d in os.listdir(GRA) if os.path.isdir(os.path.join(GRA, d, d)))
ratio = g5m.ratio_gra(gra_dirs)
def leer(p): return list(csv.DictReader(open(p, newline=''))) if os.path.exists(p) else []
EJ = [("R1_A", "A"), ("R1_B", "B"), ("R2_B", "B"), ("R2_A", "A")]
out = {"ratio_caracteres_token_GRA": round(ratio, 3), "ejecuciones": {}, "perfiles": defaultdict(dict), "privacidad": {}}
for ej, brazo in EJ:
    dirs = [os.path.join(R, ej + s) for s in ("_G", "_P") if os.path.exists(os.path.join(R, ej + s, "99_resumen.txt"))]
    if not dirs: continue
    out["ejecuciones"][ej] = g5m.serie(ej, dirs, ratio)
    # oraculo de esta ejecucion
    mat = leer(os.path.join(ORA, ej, "matriz_10_aspectos.csv"))
    det = json.load(open(os.path.join(ORA, ej, "detalle.json"))) if os.path.exists(os.path.join(ORA, ej, "detalle.json")) else None
    tot = Counter()
    for r in mat:
        for k, v in r.items():
            if re.match(r"A\d+_", k): tot[v] += 1
    ap, fa = tot.get("APROBADO", 0), tot.get("FALLO", 0)
    out["ejecuciones"][ej]["oraculo"] = {**tot, "aprobacion_tecnica": f"{ap}/{ap+fa}"}
    # por perfil
    gen = [r for d in dirs for r in leer(os.path.join(d, "generacion_ia.csv"))]
    met = [r for d in dirs for r in leer(os.path.join(d, "predicciones_metricas.csv"))]
    ints = [r for d in dirs for r in leer(os.path.join(d, "intentos_ia.csv"))]
    sem = [r for d in dirs for r in leer(os.path.join(d, "semanas_integral.csv"))]
    priv = [r for d in dirs for r in leer(os.path.join(d, "privacidad_inputs.csv"))]
    for p in sorted({r["id"] for r in gen}):
        g = [r for r in gen if r["id"] == p]; fin = g[-1]
        m = [x for x in met if x["etiqueta"].split("/")[0] == p]
        o = next((r for r in mat if r["id"] == p), {})
        out["perfiles"][p][ej] = {
            "origen_plan_inicial": fin["generation_source"] or "SIN_PLAN",
            "valida_al_primer_intento": any(r["intento"] == "1" and r["resultado_proveedor"] == "RESPUESTA" and r["rechazada_por_el_backend"] == "NO" for r in g),
            "llamadas_generacion": sum(1 for x in m if x["tipo"] == "GENERACION"),
            "rechazos": [r["motivos"][:160] for r in g if r["rechazada_por_el_backend"] == "SI"],
            "errores_proveedor": [r["resultado_proveedor"] + ":" + (r.get("error_generacion") or "")[:80] for r in g if r["resultado_proveedor"] not in ("RESPUESTA", "", "SIN_LLAMADA")],
            "adaptaciones": [f'{r["etiqueta"].split("/")[1]}:{r["motivo"]}/{r["source"]}/pub={r["publicable"]}' + (f'/problemas={r["problemas"][:80]}' if r["problemas"] else "") for r in ints if r["etiqueta"].split("/")[0] == p and r["intento"] not in ("0", "")],
            "decisiones_semana": [f'{r["semana"]}:{r["v32_decision"]}/{r["v32_status"]}/{r["v32_generation_source"]}' for r in sem if r["id"] == p],
            "llamadas_adaptacion": sum(1 for x in m if x["tipo"] == "ADAPTACION"),
            "latencia_s": round(sum(int(x["ms"]) for x in m) / 1000, 1),
            "cota_usd": round(sum(float(x["usd"]) for x in m), 4),
            "oraculo": {k: v for k, v in o.items() if re.match(r"A\d+_", k)},
            "oraculo_revision_catalogo": o.get("revision_catalogo", ""),
            "oraculo_motivos_fallo": o.get("motivos_fallo", ""),
        }
    # privacidad
    c = Counter(); n = len(priv); con = sum(1 for r in priv if r.get("input_disponible") == "True")
    for r in priv:
        for k, v in r.items():
            if k.startswith("n_") and v not in ("", None): c[k] += int(v)
    efe = Counter(r.get("reasoning_effort") for r in priv if r.get("input_disponible") == "True")
    mod = Counter(r.get("modelo") for r in priv)
    out["privacidad"][ej] = {"brazo": brazo, "predicciones": n, "con_input_leido": con, "apariciones": dict(c), "reasoning_effort": dict(efe), "modelos": dict(mod)}
json.dump(out, open(os.path.join(R, "ANALISIS_ETAPA1.json"), "w"), ensure_ascii=False, indent=1)
for ej, s in out["ejecuciones"].items():
    print(ej, json.dumps({k: s[k] for k in ("validas_a_la_primera", "intentos_hasta_valida(1/2/3)", "planes_por_origen", "propuestas_rechazadas", "errores_proveedor_generacion", "llamadas_generacion", "llamadas_adaptacion", "adaptaciones_con_ia(motivo,source)", "latencia_llamada_generacion", "latencia_llamada_adaptacion", "usd_arnes", "usd_estimado_minimo_sin_razonamiento", "bloqueos_presupuesto", "incidencias", "oraculo")}, ensure_ascii=False))
for ej, s in out["privacidad"].items(): print("PRIV", ej, json.dumps(s, ensure_ascii=False))
