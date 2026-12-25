# Tabla pareada de la evaluacion reducida de V29: por (celda, perfil), brazo OFF (grabado) frente a ENFORCE con Luna real
# y frente al peor caso del replay (la IA no corrige). Uso: python3 -I pareada_v29.py <real.json> <peor.json> <eval> <salida.json>
import csv, json, sys, re, os, statistics as st
real, peor, EV, OUT = json.load(open(sys.argv[1])), json.load(open(sys.argv[2])), sys.argv[3], sys.argv[4]
filas = []
for c in ['R1_B_G', 'R1_B_P', 'R2_B_G', 'R2_B_P']:
    off, enf, wc = real['OBSERVE_' + c]['replay'], real['ENFORCE_' + c]['replay'], peor['ENFORCE_' + c]['replay']
    obs = real['ENFORCE_' + c]['observaciones']
    perfiles = sorted(off)
    for i, p in enumerate(perfiles):
        u = i + 1  # user_id en orden de alta (O-perfiles en orden)
        mias = [l for l in obs if l.startswith('DOSIS_SEMANAL_IA user=%d ' % u)]
        ex1 = re.search(r'exigibles=\[(.*?)\]', mias[0]).group(1) if mias else ''
        nf1 = re.search(r'no_factibles=\[(.*?)\]', mias[0]).group(1) if mias else ''
        filas.append(dict(celda=c, perfil=p, deficit_factible=bool(ex1), exigibles_intento1=ex1, no_factibles_intento1=nf1,
            rechazos_v29=sum('(rechaza)' in l for l in mias),
            off=dict(origen=off[p]['origen'], intentos=off[p]['intentos'], estado=off[p]['estado'], bajo=off[p]['bajo'],
                     aer=off[p]['aer'], pct_m=off[p]['pct_m']),
            enforce_real=dict(origen=enf[p]['origen'], intentos=enf[p]['intentos'], estado=enf[p]['estado'], bajo=enf[p]['bajo'],
                     aer=enf[p]['aer'], pct_m=enf[p]['pct_m'], v4=enf[p]['v4']),
            enforce_peor=dict(origen=wc[p]['origen'], intentos=wc[p]['intentos'], estado=wc[p]['estado'], bajo=wc[p]['bajo'])))
reales = []
for c in ['R1_B_G', 'R1_B_P', 'R2_B_G', 'R2_B_P']:
    reales += [dict(r, celda=c) for r in csv.DictReader(open(os.path.join(EV, 'ENFORCE_' + c, 'replay', 'reales.csv')))]
json.dump(dict(filas=filas, reales=reales), open(OUT, 'w'), indent=1, ensure_ascii=False)
F = [f for f in filas if f['deficit_factible']]
def cuenta(xs, k): return sum(1 for x in xs if k(x))
print('generaciones semana 1:', len(filas), '| con deficit factible en el intento 1:', len(F))
for f in filas:
    print('%-7s %s %-5s off %-11s/%d %-14s | real %-11s/%d %-14s bajo=%s | peor %s/%d %s' % (f['celda'], f['perfil'],
        'FACT' if f['deficit_factible'] else '-', f['off']['origen'], f['off']['intentos'], f['off']['estado'],
        f['enforce_real']['origen'], f['enforce_real']['intentos'], f['enforce_real']['estado'], f['enforce_real']['bajo'],
        f['enforce_peor']['origen'], f['enforce_peor']['intentos'], f['enforce_peor']['estado']))
print('DOSIS_OBJETIVO  off %d  real %d  peor %d  (de %d)' % (cuenta(filas, lambda f: f['off']['estado'] == 'DOSIS_OBJETIVO'),
      cuenta(filas, lambda f: f['enforce_real']['estado'] == 'DOSIS_OBJETIVO'), cuenta(filas, lambda f: f['enforce_peor']['estado'] == 'DOSIS_OBJETIVO'), len(filas)))
print('con deficit factible (%d): IA corrige %d | motor de reglas %d | IA sin rechazo final? %d' % (len(F),
      cuenta(F, lambda f: f['enforce_real']['origen'] == 'AI'), cuenta(F, lambda f: f['enforce_real']['origen'] == 'RULE_ENGINE'),
      cuenta(F, lambda f: f['enforce_real']['origen'] == 'AI' and f['enforce_real']['estado'] != 'DOSIS_OBJETIVO')))
print('  de ellas DOSIS_OBJETIVO real:', cuenta(F, lambda f: f['enforce_real']['estado'] == 'DOSIS_OBJETIVO'))
print('V4 (<=100%% minutos) en real:', all(all(f['enforce_real']['v4']) for f in filas), 'max pct', max(max(f['enforce_real']['pct_m']) for f in filas))
pm = lambda k: st.median([x for f in filas for x in f[k]['pct_m']])
print('mediana %% minutos por sesion: off %.1f real %.1f' % (pm('off'), pm('enforce_real')))
pt = [float(r['predict_time_s']) for r in reales]; es = [float(r['espera_s']) for r in reales]
print('reales', len(reales), 'ok', cuenta(reales, lambda r: r['estado'] == 'succeeded'), 'predict_time med %.1f max %.1f  espera med %.1f max %.1f' % (st.median(pt), max(pt), st.median(es), max(es)))
print('cota USD total %.3f' % sum(float([r for r in reales if r['celda'] == c][-1]['cota_usd_acumulada']) for c in {r['celda'] for r in reales}))
