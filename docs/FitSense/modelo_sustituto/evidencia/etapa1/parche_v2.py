import sys
src, dst = sys.argv[1], sys.argv[2]
t = open(src).read()
def r(a, b):
    global t
    assert a in t, a[:70]
    t = t.replace(a, b, 1)
r('export FITSENSE_AI_MODEL="${OWNER_MODEL#*/}"',
  'export FITSENSE_AI_MODEL="${OWNER_MODEL#*/}"\n'
  '# v2 (17/12/2026): la cota por prediccion la calcula el BACKEND con fitsense.ai.cost.*; sin esto usa 0,25/2,00.\n'
  'export FITSENSE_AI_COST_INPUT_USD_PER_MILLION=1.00 FITSENSE_AI_COST_OUTPUT_USD_PER_MILLION=6.00')
i = t.index("gastado() { python3"); j = t.index("PY\n}", i) + 4
nuevo = ('gastado() { python3 - "$R" <<' + "'PY'\n"
         "import sys,glob,re\n"
         "n=0;u=0.0\n"
         "for f in glob.glob(sys.argv[1]+\"/*/consumo_replicate.log\"):\n"
         "    for l in open(f):\n"
         "        n+=1; m=re.search(r\"caracteres_entrada=(-?\\d+)\",l)\n"
         "        ce=int(m.group(1)) if m else -1\n"
         "        u+= 0.40 if ce<0 else (ce+256)*1e-6+16000*6e-6\n"
         "print(n, round(u,4))\n"
         "PY\n}")
t = t[:i] + nuevo + t[j:]
r('pagado() { W=$1; nombre=$2; gate=$3; shift 3',
  'pagado() { W=$1; nombre=$2; gate=$3; shift 3\n'
  '  if [ -f "$R/$nombre/99_resumen.txt" ]; then echo "YA EJECUTADO $nombre (se conserva, no se repite)" | tee -a "$R/presupuesto.txt"; return 0; fi')
r('V0=$(version);', 'V0=${V0:-$(version)};')
open(dst, "w").write(t)
