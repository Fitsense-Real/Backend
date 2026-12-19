# Resume la reproduccion local de las 10 celdas QINS (17 sesiones) en OFF y ENFORCE.
# Uso: python3 -I resumen_reproduccion.py <carpeta RES> <salida .json> <salida .md>
import csv, glob, json, os, re, sys
csv.field_size_limit(10**9)
RES, OJ, OM = sys.argv[1], sys.argv[2], sys.argv[3]
CELDAS = [("R1_A", "O01"), ("R1_A", "O07"), ("R1_A", "O20"), ("R1_B", "O01"), ("R2_A", "O07"), ("R2_A", "O20"),
          ("R2_B", "O05"), ("R2_B", "O07"), ("R2_B", "O13"), ("R2_B", "O20")]


def grupo(ej, pid):
    return f"{ej}_P" if pid in ("O19", "O20") else f"{ej}_G"


def peticiones(d):
    return list(csv.DictReader(open(f"{d}/replay/peticiones.csv")))


def intentos(d, pid):
    return [r for r in csv.DictReader(open(f"{d}/k20/generacion_ia.csv")) if r["id"] == pid]


out, filas_md, total_sesiones, total_rechazadas = [], [], 0, 0
for ej, pid in CELDAS:
    g = grupo(ej, pid)
    off, enf = f"{RES}/OFF_{g}", f"{RES}/ENFORCE_{g}"
    c_off = json.load(open(f"{off}/comparacion.json"))[pid]
    c_enf = json.load(open(f"{enf}/comparacion.json"))[pid]
    publicadas = [s for s in c_off["reproducido"]["sesiones"] if s["clase"] == "INSUFICIENTE"]
    # El intento publicado en la etapa 1 (OFF) es el ultimo; en ENFORCE, el intento que recibio esa misma propuesta.
    n_pub = int(c_off["grabado"]["intentos"])
    ints = intentos(enf, pid)
    v28_por_intento = {r["intento"]: re.findall(r"V28: el entrenamiento del (\S+) tiene (\d+) ejercicios de trabajo y (\d+) series", r["motivos"]) for r in ints}
    otros_por_intento = {r["intento"]: sorted(set(re.findall(r"\b(V\d+):", r["motivos"])) - {"V28"}) for r in ints}
    v28_pub = {f for f, _, _ in v28_por_intento.get(str(n_pub), [])}
    regla = c_enf["reproducido"]
    for s in publicadas:
        total_sesiones += 1
        rech = s["fecha"] in v28_pub
        total_rechazadas += rech
        filas_md.append(f"| {ej} | {pid} | {s['fecha']} | {s['enfoque']} | {s['minutos']} | {s['ejercicios_trabajo']} | "
                        f"{s['series_efectivas']} | {s['clase']} | {'SI (intento ' + str(n_pub) + ')' if rech else 'NO'} |")
    out.append({"celda": f"{ej}/{pid}", "grupo": g,
                "off_identico_a_etapa1": c_off["identico"],
                "etapa1": {"origen": c_off["grabado"]["origen"], "intentos": c_off["grabado"]["intentos"],
                           "insuficientes": len(publicadas)},
                "enforce": {"origen": regla["origen"], "intentos_total": regla["intentos"],
                            "insuficientes_publicadas": sum(1 for s in regla["sesiones"] if s["clase"] == "INSUFICIENTE"),
                            "sesiones_publicadas": [{"fecha": s["fecha"], "enfoque": s["enfoque"],
                                                      "ejercicios_trabajo": s["ejercicios_trabajo"],
                                                      "series_efectivas": s["series_efectivas"], "clase": s["clase"]}
                                                     for s in regla["sesiones"]],
                            "v28_por_intento": v28_por_intento, "otros_motivos_por_intento": otros_por_intento,
                            "emparejamiento_replay": [r["emparejamiento"] for r in peticiones(enf)]},
                "propuesta_publicada_en_etapa1_rechazada_por_v28": sorted(v28_pub)})

exentas = 0
for d in glob.glob(f"{RES}/ENFORCE_*"):
    exentas += sum(1 for l in open(f"{d}/maven.log", errors="replace") if "CALIDAD_SESION_IA" in l and "exentas=" in l)
res = {"sesiones_qins": total_sesiones, "rechazadas_por_v28": total_rechazadas, "lineas_exentas": exentas,
       "off_identicas": sum(1 for x in out if x["off_identico_a_etapa1"]), "celdas": out}
json.dump(res, open(OJ, "w"), ensure_ascii=False, indent=1)
cab = ("| Ejecución | Perfil | Fecha | Enfoque | Min. declarados | Ej. trabajo | Series efectivas | Clase (OFF = etapa 1) | "
       "V28 la rechaza en ENFORCE |\n|---|---|---|---|---|---|---|---|---|")
open(OM, "w").write(cab + "\n" + "\n".join(filas_md) + "\n")
print("sesiones", total_sesiones, "rechazadas", total_rechazadas, "exentas", exentas, "off_identicas", res["off_identicas"], "/", len(out))
for x in out:
    e = x["enforce"]
    print(x["celda"], "| etapa1", x["etapa1"], "| ENFORCE", e["origen"], "int", e["intentos_total"], "INSUF", e["insuficientes_publicadas"],
          "| V28", {k: len(v) for k, v in e["v28_por_intento"].items()}, "| otros", e["otros_motivos_por_intento"], "|", e["emparejamiento_replay"])
