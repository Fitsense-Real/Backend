# Linea base: estado de dosis de los planes grabados de la etapa 1 (planning_policy_trace). Uso: python3 -I linea_base_etapa1.py <carpeta R> <salida.json>
import csv, json, sys, glob, collections, os
csv.field_size_limit(10**9)
base = sys.argv[1]
filas = []
for d in sorted(glob.glob(base + '/R*_*')):
    corrida = os.path.basename(d)
    perfil = {r['user_id']: r['id'] for r in csv.DictReader(open(d + '/usuarios.csv'))}
    for r in csv.DictReader(open(d + '/tablas/weekly_training_plans.csv')):
        t = json.loads(r['planning_policy_trace'] or '{}')
        dos = t.get('dosis') or {}
        if not dos: continue
        ses = t.get('sesiones') or []
        filas.append(dict(corrida=corrida, perfil=perfil.get(r['user_id']), semana=int(r['week_number']),
                          origen=r['generation_source'], contexto=t.get('contexto'), estado=dos.get('estado'),
                          bajo=dos.get('grupos_bajo_objetivo') or [], aer=dos.get('aerobico_trabajo_minutos'),
                          aer_obj=dos.get('aerobico_objetivo_minutos'), series=dos.get('series_por_grupo'),
                          pct=[s.get('pct_de_m') for s in ses]))
json.dump(filas, open(sys.argv[2], 'w'))
c = collections.Counter((f['contexto'], f['origen'], f['estado']) for f in filas)
for k, v in sorted(c.items(), key=lambda x: (str(x[0]))): print(k, v)
g = [f for f in filas if f['contexto'] == 'GENERACION']
for o in ('AI', 'RULE_ENGINE'):
    x = [f for f in g if f['origen'] == o]
    if not x: continue
    pcts = [p for f in x for p in f['pct'] if p is not None]
    lim = sum(f['estado'] == 'DOSIS_LIMITADA' for f in x)
    print(f"GENERACION {o}: planes {len(x)}, DOSIS_LIMITADA {lim} ({100*lim/len(x):.0f} %), mediana % de M por sesion {sorted(pcts)[len(pcts)//2] if pcts else None}")
    print('   grupos bajo objetivo:', collections.Counter(gr for f in x for gr in f['bajo']).most_common(), '| aerobico bajo:', sum(1 for f in x if (f['aer_obj'] or 0) > 0 and (f['aer'] or 0) < f['aer_obj']))
