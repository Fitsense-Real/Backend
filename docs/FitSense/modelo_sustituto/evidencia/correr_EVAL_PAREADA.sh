# Evaluacion pareada PR-1.7 vs PR-1.8 (M1/M3) con el MISMO modelo sustituto en Replicate.
# Etapas 0 y 1 EJECUTADAS el 17/12/2026 (ver 08 y 09). Esta es la version CORREGIDA tras la etapa 1:
#  - exporta las tarifas de cota del backend (antes usaba 0,25/2,00 de gpt-5-mini);
#  - recalcula el gasto con los caracteres reales de cada prediccion;
#  - el tope de llamadas ya no se deriva del presupuesto (truncaba R2_A_G); el presupuesto lo vigila max-usd
#    con la reserva por llamada, que bloquea cualquier llamada que pudiera superar el tope autorizado.
# Cualquier nueva ejecucion requiere autorizacion expresa de gasto (ver 04_EVALUACION_PAREADA.md y 05_PRESUPUESTO.md).
# No cambia codigo ni variables de staging/produccion: el modelo se elige solo para el proceso Maven de esta
# evaluacion, mediante FITSENSE_AI_BASE_URL y FITSENSE_AI_MODEL (Spring las lee como fitsense.ai.base-url/model).
#
# Uso:
#   A=<worktree PR-1.7 (generation 7de50769)> B=<worktree PR-1.8 (cabeza de #119)> R=<carpeta salida> \
#   MAXUSD=16 ETAPA=0|1 bash correr_EVAL_PAREADA.sh
#
# ETAPA=0: humo (1 perfil fuera de la comparacion, O02, solo con A). Confirma permiso de ejecucion, que el modelo
#          acepta reasoning_effort=medium/verbosity=low/max_completion_tokens=16000, si informa tokens, latencia y
#          que el JSON se parsea. Tope 1,00 USD por cota.
# ETAPA=1: 10 perfiles x {A,B} x 2 repeticiones en orden ABBA, misma version del modelo, mismo arnes, cohorte O,
#          oraculo v1.4 y validadores. Si la version del modelo cambia durante la etapa, se detiene.
set -u
: "${A:?} ${B:?} ${R:?} ${ETAPA:?}"; MAXUSD=${MAXUSD:-16}
OWNER_MODEL=${OWNER_MODEL:-openai/gpt-5.6-luna}
export FITSENSE_AI_BASE_URL="https://api.replicate.com/v1/models/$OWNER_MODEL/predictions"
export FITSENSE_AI_MODEL="${OWNER_MODEL#*/}"
# v2 (17/12/2026): la cota por prediccion la calcula el BACKEND con fitsense.ai.cost.*; sin esto usa 0,25/2,00.
export FITSENSE_AI_COST_INPUT_USD_PER_MILLION=1.00 FITSENSE_AI_COST_OUTPUT_USD_PER_MILLION=6.00
# Tarifa oficial de Replicate para gpt-5.6-luna (USD por millon), confirmada por el equipo el 17/12/2026.
TIN=${TIN:-1.00}; TOUT=${TOUT:-6.00}
# Reserva por llamada (peor caso: p90 de entrada historico ~74k tokens + 16k de salida al tope).
RESERVA=${RESERVA:-0.40}  # peor llamada historica de estos perfiles ~0,40 por cota
CAPT=${CAPT:-}  # opcional: script que lee los inputs reales de cada prediccion (evidencia/etapa1/capturar_inputs.py)
MAXLLAMADAS=${MAXLLAMADAS:-60}  # tope estructural por grupo (no presupuestario)
OSHA=9b996825a6c146f156b7bd8d585a024cb1ccc44adf2054b11f1badb5de2b2106
mkdir -p "$R"
for W in "$A" "$B"; do test -z "$(git -C "$W" status --porcelain)" || { echo "DETENIDO: $W con cambios"; exit 1; }; done
echo "A=$(git -C "$A" rev-parse HEAD) B=$(git -C "$B" rev-parse HEAD) modelo=$OWNER_MODEL tarifa=$TIN/$TOUT" | tee "$R/config.txt"
dk() { docker info >/dev/null 2>&1 || { (nohup dockerd > "$R/dockerd.log" 2>&1 &); sleep 20; }; }
version() { curl -sS "https://api.replicate.com/v1/models/$OWNER_MODEL" | python3 -c "import json,sys;print(json.load(sys.stdin)['latest_version']['id'])"; }
gastado() { python3 - "$R" <<'PY'
import sys,glob,re
n=0;u=0.0
for f in glob.glob(sys.argv[1]+"/*/consumo_replicate.log"):
    for l in open(f):
        n+=1; m=re.search(r"caracteres_entrada=(-?\d+)",l)
        ce=int(m.group(1)) if m else -1
        u+= 0.40 if ce<0 else (ce+256)*1e-6+16000*6e-6
print(n, round(u,4))
PY
}
V0=${V0:-$(version)}; echo "VERSION inicial: $V0 $(date -u +%FT%TZ)" | tee -a "$R/versiones.txt"
# pagado <worktree> <nombre> <compuerta USD> <args...>
pagado() { W=$1; nombre=$2; gate=$3; shift 3
  if [ -f "$R/$nombre/99_resumen.txt" ]; then echo "YA EJECUTADO $nombre (se conserva, no se repite)" | tee -a "$R/presupuesto.txt"; return 0; fi
  v=$(version); [ "$v" = "$V0" ] || { echo "DETENIDO: la version del modelo cambio ($V0 -> $v)" | tee -a "$R/versiones.txt"; exit 2; }
  read usadas usd <<< "$(gastado)"; remu=$(python3 -c "print(round($MAXUSD-$usd,4))")
  echo "PRESUPUESTO antes de $nombre: cota=$usd USD en $usadas predicciones; disponible $remu (compuerta $gate)" | tee -a "$R/presupuesto.txt"
  if python3 -c "import sys;sys.exit(0 if $remu<$gate else 1)"; then echo "NO EJECUTADO $nombre" | tee -a "$R/presupuesto.txt"; exit 3; fi
  dk
  ( cd "$W" && SHA=$(git rev-parse HEAD) && sh ./mvnw -o -B -ntp verify -Pintegration -DskipUTs=true -Dtest=NONE \
      -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=EvaluacionK20IT -Dfitsense.evaluacion.k20=true \
      -Dfitsense.evaluacion.k20.commit=$SHA -Dfitsense.planning.policy.allow-candidates=true \
      -Dfitsense.evaluacion.k20.salida="$R/$nombre" "$@" \
      -Dfitsense.evaluacion.k20.modo=REPLICATE -Dfitsense.evaluacion.k20.prompt=v2.1 \
      -Dfitsense.evaluacion.k20.autorizacion-replicate=SI -Dfitsense.evaluacion.k20.integral-replicate=SI \
      -Dfitsense.evaluacion.k20.generacion-ia=SI -Dfitsense.evaluacion.k20.credencial=proxy \
      -Dfitsense.evaluacion.k20.sin-metricas=COTA_POR_TOPE \
      -Dfitsense.evaluacion.k20.tarifa-entrada-usd-millon=$TIN -Dfitsense.evaluacion.k20.tarifa-salida-usd-millon=$TOUT \
      -Dfitsense.evaluacion.k20.max-llamadas=$MAXLLAMADAS -Dfitsense.evaluacion.k20.max-usd=$remu \
      -Dfitsense.evaluacion.k20.coste-por-llamada=$RESERVA ) > "$R/$nombre.log" 2>&1
  echo "RUN $nombre $(grep -E 'BUILD (SUCCESS|FAILURE)' "$R/$nombre.log") $(grep -o 'usuarios=[0-9]* llamadas=[0-9]* incidencias=[0-9]*' "$R/$nombre.log")" | tee -a "$R/presupuesto.txt"
  grep -h "llamadas_proveedor\|usd_medido\|bloqueo\|modelo_ia" "$R/$nombre/99_resumen.txt" "$R/$nombre/"*config* 2>/dev/null | tee -a "$R/presupuesto.txt"
  [ -z "$CAPT" ] || python3 -I "$CAPT" "$R/$nombre" | tee -a "$R/presupuesto.txt"
}
bo="-Dfitsense.planning.policy=PLAN-REV-2.0 -Dfitsense.evaluacion.k20.integral=true -Dfitsense.evaluacion.k20.perfiles-sha256=$OSHA"
pf() { echo "-Dfitsense.evaluacion.k20.perfiles=$1/docs/FitSense/evaluacion_integral_O/cohorte/O_PERFILES.csv"; }
pp="-Dfitsense.evaluacion.k20.progresion=true"
G=O01,O04,O05,O06,O07,O08,O13,O14
if [ "$ETAPA" = 0 ]; then
  MAXUSD=1.00; pagado "$A" S0_O02 0.70 $bo $(pf "$A") -Dfitsense.evaluacion.k20.solo=O02
else
  # Orden ABBA. Cada grupo solo empieza si cabe su compuerta; si no, la etapa se detiene (exit 3) y se declara
  # INCOMPLETA: no se publican comparaciones con repeticiones desequilibradas.
  for rep in 1 2; do
    if [ $rep = 1 ]; then ORD="A B"; else ORD="B A"; fi
    for X in $ORD; do W=$([ $X = A ] && echo "$A" || echo "$B")
      pagado "$W" R${rep}_${X}_G 3.20 $bo $(pf "$W") -Dfitsense.evaluacion.k20.solo=$G
      pagado "$W" R${rep}_${X}_P 0.75 $bo $(pf "$W") -Dfitsense.evaluacion.k20.solo=O19,O20 $pp
    done
  done
fi
echo "VERSION final: $(version) $(date -u +%FT%TZ)" | tee -a "$R/versiones.txt"
echo "GASTO TOTAL (cota): $(gastado)" | tee -a "$R/presupuesto.txt"
echo FIN_EVAL_PAREADA
