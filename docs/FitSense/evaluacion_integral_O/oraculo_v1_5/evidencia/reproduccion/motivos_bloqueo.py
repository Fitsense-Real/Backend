# Por corrida y perfil: notas "no hubo paso ni bloqueo" de v1.4, las que quedan en v1.5, y motivo de cada bloqueo justificado.
import csv, json, os, re, sys, collections
ORA, OUT = sys.argv[1:3]
filas = []
for n in sorted(os.listdir(os.path.join(ORA, "v1_5"))):
    b = os.path.join(ORA, "v1_5", n)
    if not os.path.isdir(b):
        continue
    da = {x["id"]: x for x in json.load(open(os.path.join(ORA, "v1_4", n, "detalle.json")))}
    db = {x["id"]: x for x in json.load(open(os.path.join(b, "detalle.json")))}
    ex = json.load(open(os.path.join(b, "detalle_v1_5.json")))
    for k in sorted(db):
        bl = ex[k].get("progresion_bloqueada_justificada") or []
        n14 = sum("no hubo paso ni bloqueo" in x for x in da[k]["notas"]["A7_progresion"])
        n15 = sum("no hubo paso ni bloqueo" in x for x in db[k]["notas"]["A7_progresion"])
        if not bl and not n14:
            continue
        cat = collections.Counter()
        for x in bl:
            m = x["motivo"]
            tipos = set()
            if re.search(r"PROGRESION de [^;]*= [0-9.]+ % > [0-9.]+ %", m): tipos.add("PASO>5%")
            if "> techo" in m: tipos.add("TECHO_1,10")
            if "RECUPERACION" in m: tipos.add("RECUPERACION>10%")
            if "REINCORPORACION" in m: tipos.add("REINCORPORACION_1a")
            if not tipos: tipos.add(m[:40])
            cat["+".join(sorted(tipos))] += 1
        ej = bl[0]["motivo"][:230] if bl else ""
        filas.append({"corrida": n, "id": k, "A7_v1_4": da[k]["estados"]["A7_progresion"],
                      "A7_v1_5": db[k]["estados"]["A7_progresion"], "clase_v1_5": ex[k].get("a7_clase"),
                      "pasos_ejecutados": len(db[k].get("pasos", [])),
                      "notas_sin_paso_v1_4": n14, "notas_sin_paso_v1_5": n15,
                      "sesiones_ciclo_bloqueo_justificado": len(bl), "motivos": json.dumps(dict(cat)), "ejemplo": ej})
with open(os.path.join(OUT, "bloqueos_justificados_por_perfil.csv"), "w", newline="", encoding="utf-8") as f:
    w = csv.DictWriter(f, fieldnames=list(filas[0]), lineterminator="\n"); w.writeheader(); w.writerows(filas)
for r in filas:
    print(r["corrida"], r["id"], r["A7_v1_4"], "->", r["A7_v1_5"], r["clase_v1_5"], "pasos", r["pasos_ejecutados"],
          "notas14/15", r["notas_sin_paso_v1_4"], r["notas_sin_paso_v1_5"], "bloq", r["sesiones_ciclo_bloqueo_justificado"], r["motivos"])
    print("    ", r["ejemplo"][:200])
