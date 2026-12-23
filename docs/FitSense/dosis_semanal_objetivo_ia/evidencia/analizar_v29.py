# Resume el replay de V29 (sin red ni coste): por celda y modo, el plan de generacion de la semana 1 de cada perfil.
# Uso: python3 -I analizar_v29.py <carpeta replay> <carpeta R etapa 1> <salida.json>
import csv, json, sys, os, re, collections
csv.field_size_limit(10**9)
RES, E, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
def rows(p): return list(csv.DictReader(open(p)))
def plan_s1(base):
    perfil = {r['user_id']: r['id'] for r in rows(base + '/usuarios.csv')}
    out = {}
    for r in sorted(rows(base + '/tablas/weekly_training_plans.csv'), key=lambda r: int(r['plan_id'])):
        if r['week_number'] != '1' or perfil.get(r['user_id']) in out: continue
        t = json.loads(r['planning_policy_trace'] or '{}'); d = t.get('dosis') or {}
        ses = t.get('sesiones') or []
        out[perfil[r['user_id']]] = dict(origen=r['generation_source'], intentos=int(r['generation_attempts'] or 0),
            estado=d.get('estado'), bajo=d.get('grupos_bajo_objetivo'), series=d.get('series_por_grupo'),
            aer=d.get('aerobico_trabajo_minutos'), aer_obj=d.get('aerobico_objetivo_minutos'),
            pct_m=[s.get('pct_de_m') for s in ses], v4=[s.get('dentro_limite_v4_aplicado') for s in ses],
            clases=[s.get('clase') for s in d.get('sesiones', [])])
    return out
res = {}
for celda in sorted(os.listdir(RES)):
    m = re.match(r'(OBSERVE|ENFORCE)_(R\d_B_[GP])$', celda)
    if not m or not os.path.exists(os.path.join(RES, celda, 'k20')): continue
    modo, c = m.groups()
    k20 = os.path.join(RES, celda, 'k20'); sub = [os.path.join(k20, x) for x in os.listdir(k20)]
    base = next((s for s in sub + [k20] if os.path.exists(os.path.join(s, 'usuarios.csv'))), None)
    log = open(os.path.join(RES, celda, 'maven.log'), errors='replace').read()
    obs = [re.sub(r'\x1b\[[0-9;]*m', '', l) for l in re.findall(r'DOSIS_SEMANAL_IA user=\d+ semana=1 intento=\d+ modo=\w+ exigibles=.*', log)]
    pet = collections.Counter(r['emparejamiento'] for r in rows(os.path.join(RES, celda, 'replay', 'peticiones.csv')) if r['metodo'] == 'POST')
    res[celda] = dict(modo=modo, celda=c, replay=plan_s1(base), grabado=plan_s1(os.path.join(E, c)),
                      predicciones=dict(pet), observaciones=obs)
json.dump(res, open(OUT, 'w'), indent=1, ensure_ascii=False)
for k, v in res.items():
    print('==', k, 'predicciones', sum(v['predicciones'].values()), v['predicciones'])
    for p, x in sorted(v['replay'].items()):
        g = v['grabado'].get(p, {})
        print(f"  {p} grab {g.get('origen')}/{g.get('intentos')} {g.get('estado')} bajo={g.get('bajo')} aer={g.get('aer')}/{g.get('aer_obj')}"
              f" | rep {x['origen']}/{x['intentos']} {x['estado']} bajo={x['bajo']} aer={x['aer']}/{x['aer_obj']} pct_m={x['pct_m']} v4={set(x['v4'])}")
