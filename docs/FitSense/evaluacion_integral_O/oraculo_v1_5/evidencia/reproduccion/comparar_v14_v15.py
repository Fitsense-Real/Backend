# Comparacion v1.4 (congelado) / v1.5 en las 10 corridas, y reproducibilidad de v1.4 frente a los resultados oficiales.
import csv, filecmp, json, os, sys
csv.field_size_limit(sys.maxsize)
SP, CDQ, ORA, OUT = sys.argv[1:5]
G = "/home/user/ora15/docs/FitSense/evaluacion_integral_O"
OFICIAL = {
    "GRA_R1": (G + "/generacion_ia_real/evidencia/oraculo/oraculo_R1_v1_4", "v1.4"),
    "GRA_R2": (G + "/generacion_ia_real/evidencia/oraculo/oraculo_R2_v1_4", "v1.4"),
    "R_O": (G + "/replicate_real/evidencia/oraculo/oraculo_R_O_v1_3", "v1.3"),
    "Rp_O": (G + "/replicate_real/evidencia/oraculo/oraculo_Rp_O_v1_3", "v1.3"),
    "E1_R1_A": (SP + "/etapa1/ORA/R1_A", "v1.4"), "E1_R1_B": (SP + "/etapa1/ORA/R1_B", "v1.4"),
    "E1_R2_A": (SP + "/etapa1/ORA/R2_A", "v1.4"), "E1_R2_B": (SP + "/etapa1/ORA/R2_B", "v1.4"),
    "Bp_R1_B": (CDQ + "/docs/FitSense/aceptacion_calidad_sesion_ia/evidencia/reevaluacion_B/oraculo/R1_B_matriz.csv", "v1.4"),
    "Bp_R2_B": (CDQ + "/docs/FitSense/aceptacion_calidad_sesion_ia/evidencia/reevaluacion_B/oraculo/R2_B_matriz.csv", "v1.4"),
}
def ruta_m(d):
    return d if d.endswith(".csv") else os.path.join(d, "matriz_10_aspectos.csv")
def mat(d):
    return {r["id"]: r for r in csv.DictReader(open(ruta_m(d), encoding="utf-8"))}
def det(d):
    return {x["id"]: x for x in json.load(open(os.path.join(d, "detalle.json"), encoding="utf-8"))}
def aprob(m):
    a = f = 0
    for r in m.values():
        for k, v in r.items():
            if k[:1] == "A" and k[1:2].isdigit():
                a += v == "APROBADO"; f += v == "FALLO"
    return a, f
filas, difs, clases = [], [], []
for n, (of, vof) in OFICIAL.items():
    a, b = os.path.join(ORA, "v1_4", n), os.path.join(ORA, "v1_5", n)
    ma, mb, mo = mat(a), mat(b), mat(of)
    repro = filecmp.cmp(ruta_m(of), os.path.join(a, "matriz_10_aspectos.csv"), shallow=False)
    da, db = det(a), det(b)
    extra = json.load(open(os.path.join(b, "detalle_v1_5.json"), encoding="utf-8"))
    iguales_bytes = all(filecmp.cmp(os.path.join(a, f), os.path.join(b, f), shallow=False) for f in
                        ("matriz_10_aspectos.csv", "detalle.json", "semanas.csv", "adaptaciones.csv",
                         "pasos_progresion.csv", "huella_normalizada.txt"))
    (ap14, fa14), (ap15, fa15) = aprob(ma), aprob(mb)
    n_dif = 0
    for k in sorted(da):
        for asp in da[k]["estados"]:
            ea, eb = da[k]["estados"][asp], db[k]["estados"][asp]
            ca, cb = da[k]["checks"][asp], db[k]["checks"][asp]
            na, nb = da[k]["notas"][asp], db[k]["notas"][asp]
            if ea != eb or ca != cb or na != nb:
                n_dif += 1
                difs.append({"corrida": n, "id": k, "aspecto": asp, "v1_4": ea, "v1_5": eb,
                             "tipo": "veredicto" if ea != eb else ("comprobaciones" if ca != cb else "solo notas"),
                             "fallo_v1_4": " | ".join(ca)[:600], "nota_v1_5": " | ".join(sorted(set(nb) - set(na)))[:600]})
        x = extra[k]
        if x.get("sust_seg_1_justificadas") or x.get("progresion_bloqueada_justificada"):
            clases.append({"corrida": n, "id": k, "A6": db[k]["estados"]["A6_mantenimiento"],
                           "sust_seg_1": ";".join(f"C{s['ciclo']} {s['sesion']}: {s['quitado']}->{s['puesto']}"
                                                  for s in x.get("sust_seg_1_justificadas") or []) or "-",
                           "A7": db[k]["estados"]["A7_progresion"], "a7_clase": x.get("a7_clase"),
                           "ciclos_bloqueo": len({b_["ciclo"] for b_ in x.get("progresion_bloqueada_justificada") or []})})
    filas.append({"corrida": n, "oficial": f"{vof} {os.path.basename(of)}", "v1_4_reproduce_oficial": repro,
                  "v1_4": f"{ap14}/{ap14 + fa14}", "v1_5": f"{ap15}/{ap15 + fa15}",
                  "salida_identica_byte_a_byte": iguales_bytes, "diferencias_perfil_aspecto": n_dif,
                  "a7_clases_v1_5": json.dumps(dict(sorted(__import__("collections").Counter(
                      x.get("a7_clase") or "SIN_RECORRIDO" for x in extra.values()).items())))})
os.makedirs(OUT, exist_ok=True)
for nombre, datos in (("comparacion_por_corrida.csv", filas), ("diferencias_v1_4_v1_5.csv", difs),
                      ("clasificacion_v1_5_casos.csv", clases)):
    with open(os.path.join(OUT, nombre), "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=list(datos[0]), lineterminator="\n")
        w.writeheader(); w.writerows(datos)
for r in filas: print(r)
print("--- diferencias"); [print(d["corrida"], d["id"], d["aspecto"], d["v1_4"], "->", d["v1_5"], d["tipo"]) for d in difs]
print("--- casos"); [print(c) for c in clases]
