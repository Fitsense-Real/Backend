# Cota del arnes K20 por perfil con tarifas de gpt-5.6-luna en Replicate (1,00 / 6,00 USD por millon, oficiales).
# Reconstruye los bytes de entrada de cada prediccion de G5M medium a partir de su cota con las tarifas de gpt-5-mini
# (cota = (bytes+256) x 0,25e-6 + 16000 x 2e-6) y la recalcula con las de luna ((bytes+256) x 1e-6 + 16000 x 6e-6).
# Uso: extraer las corridas G5M_MEDIUM_* de docs/FitSense/migracion_gpt5_mini/evidencia en DIR y
#      python3 -I cota_arnes_por_perfil.py DIR
import csv, glob, sys
SEL = {"O01", "O04", "O05", "O06", "O07", "O08", "O13", "O14", "O19", "O20"}
tot, n, per = 0.0, 0, {}
for f in glob.glob(sys.argv[1] + "/**/predicciones_metricas.csv", recursive=True):
    for r in csv.DictReader(open(f)):
        pid = r["etiqueta"].split("/")[0]
        if pid not in SEL:
            continue
        b = (float(r["usd"]) - 16000 * 2e-6) / 0.25e-6
        c = b * 1e-6 + 16000 * 6e-6
        tot += c; n += 1; per[pid] = per.get(pid, 0) + c
print("llamadas", n, "cota_por_ejecucion", round(tot, 3), "pareada_x4", round(4 * tot, 2))
print({k: round(v, 3) for k, v in sorted(per.items())})
