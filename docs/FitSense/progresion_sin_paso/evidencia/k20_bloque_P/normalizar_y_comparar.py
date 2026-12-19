import csv, json, re, sys, os, hashlib
csv.field_size_limit(10**9)
TS = re.compile(r"^\d{4}-\d{2}-\d{2}[ T]\d{2}:\d{2}:\d{2}")
UUID = re.compile(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
def limpiar_json(v, sinpaso):
    if isinstance(v, dict):
        if "progresion_sin_paso" in v:
            sinpaso.append(len(v["progresion_sin_paso"] or [])); v = {k: x for k, x in v.items() if k != "progresion_sin_paso"}
        return {k: limpiar_json(x, sinpaso) for k, x in v.items()}
    if isinstance(v, list): return [limpiar_json(x, sinpaso) for x in v]
    if isinstance(v, str) and TS.match(v): return "<ts>"
    return v
def huella(d):
    out, sinpaso = [], []
    for raiz, _, fs in os.walk(d):
        for f in sorted(fs):
            if not f.endswith(".csv"): continue
            p = os.path.join(raiz, f); rel = os.path.relpath(p, d)
            with open(p, newline="") as fh:
                filas = list(csv.reader(fh))
            for fila in filas[1:]:
                norm = []
                for x in fila:
                    if TS.match(x): x = "<ts>"
                    elif x.startswith("{") or x.startswith("["):
                        try: x = json.dumps(limpiar_json(json.loads(x), sinpaso), sort_keys=True)
                        except Exception: pass
                    x = UUID.sub("<uuid>", x)
                    norm.append(x)
                out.append(rel + "|" + "|".join(norm))
    out.sort()
    return out, sinpaso
a, sa = huella(sys.argv[1]); b, sb = huella(sys.argv[2])
ha, hb = (hashlib.sha256("\n".join(x).encode()).hexdigest() for x in (a, b))
print(f"filas {len(a)} / {len(b)} · sha256 {ha[:12]} / {hb[:12]} · iguales={a==b}")
print(f"progresion_sin_paso: base={sum(sa)} entradas en {len([x for x in sa if x])} informes · rama={sum(sb)} entradas en {len([x for x in sb if x])} informes")
if a != b:
    sa_, sb_ = set(a), set(b)
    for x in sorted(sa_ - sb_)[:5]: print("- " + x[:300])
    for x in sorted(sb_ - sa_)[:5]: print("+ " + x[:300])
