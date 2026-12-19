# Reevaluacion de V28 (CalidadDosis como criterio de aceptacion de la IA) con openai/gpt-5.6-luna en Replicate.
#
# PREPARADA, NO EJECUTADA. Una ejecucion real (sin SIMULACRO) genera coste en Replicate y exige autorizacion expresa
# de gasto: AUTORIZACION_GASTO=SI y MAXUSD explicito (ver 04_REEVALUACION_LUNA.md). Sin ellas se detiene antes de
# cualquier llamada.
#
# Diseno: el de la etapa 1 (09_ETAPA1_RESULTADOS.md de la PR #120) con V28 en ENFORCE como unica diferencia:
#   10 perfiles sinteticos de la cohorte O (8 de generacion + O19/O20 con progresion), 2 repeticiones en orden ABBA,
#   misma version fijada del modelo, razonamiento medio, mismos validadores y oraculo v1.4.
#   A' = PR-1.7 (este PR sobre generation) ; B' = PR-1.8 (este PR + #119, integracion LOCAL no publicada).
#   La linea base pareada son las ejecuciones R1/R2 de la etapa 1 (V28 en OFF de hecho: no existia).
#   SOLO=B limita la reevaluacion al brazo B' (la opcion reducida del documento).
#
# Uso real (NO ejecutar sin autorizacion):
#   A=<worktree A'> B=<worktree B'> R=<salida> MAXUSD=<tope autorizado> AUTORIZACION_GASTO=SI bash correr_REEVAL_V28.sh
# Simulacro sin red y sin coste (comprueba el guion de punta a punta contra el replay de la etapa 1):
#   A=... B=... R=... SIMULACRO=1 GRABADA=<carpeta R de la etapa 1> bash correr_REEVAL_V28.sh
set -u
: "${A:?} ${B:?} ${R:?}"
SIMULACRO=${SIMULACRO:-0}; SOLO_BRAZO=${SOLO:-AB}
AQUI=$(cd "$(dirname "$0")" && pwd)
OWNER_MODEL=openai/gpt-5.6-luna
# Version fijada en la etapa 1 (inicio y fin): si Replicate publica otra, la reevaluacion no es comparable y se detiene.
V0=243bda861594aa4e66b6c63b1358456a94cb4b6abeeff108cb7484e9352c48d0
export FITSENSE_AI_MODEL="${OWNER_MODEL#*/}"
export FITSENSE_AI_COST_INPUT_USD_PER_MILLION=1.00 FITSENSE_AI_COST_OUTPUT_USD_PER_MILLION=6.00
export FITSENSE_AI_SESSION_QUALITY=ENFORCE   # la unica diferencia con la etapa 1
TIN=1.00; TOUT=6.00; RESERVA=0.40; MAXLLAMADAS=60
OSHA=9b996825a6c146f156b7bd8d585a024cb1ccc44adf2054b11f1badb5de2b2106
if [ "$SIMULACRO" = 1 ]; then
  : "${GRABADA:?SIMULACRO necesita GRABADA=<carpeta R de la etapa 1>}"; MAXUSD=100
else
  [ "${AUTORIZACION_GASTO:-}" = SI ] || { echo "NO AUTORIZADO: falta AUTORIZACION_GASTO=SI (ninguna llamada realizada)"; exit 4; }
  : "${MAXUSD:?NO AUTORIZADO: falta MAXUSD (ninguna llamada realizada)}"
  export FITSENSE_AI_BASE_URL="https://api.replicate.com/v1/models/$OWNER_MODEL/predictions"
fi
mkdir -p "$R"
for W in "$A" "$B"; do test -z "$(git -C "$W" status --porcelain)" || { echo "DETENIDO: $W con cambios"; exit 1; }; done
for W in "$A" "$B"; do grep -q "fitsense.ai.acceptance.session-quality" "$W/src/main/resources/application.properties" \
  || { echo "DETENIDO: $W no contiene V28"; exit 1; }; done
echo "A=$(git -C "$A" rev-parse HEAD) B=$(git -C "$B" rev-parse HEAD) modelo=$OWNER_MODEL V28=ENFORCE simulacro=$SIMULACRO" | tee "$R/config.txt"
dk() { docker info >/dev/null 2>&1 || { (nohup dockerd > "$R/dockerd.log" 2>&1 &); sleep 20; }; }
version() { [ "$SIMULACRO" = 1 ] && { echo "$V0"; return; }
  curl -sS "https://api.replicate.com/v1/models/$OWNER_MODEL" | python3 -c "import json,sys;print(json.load(sys.stdin)['latest_version']['id'])"; }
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
v=$(version); [ "$v" = "$V0" ] || { echo "DETENIDO: la version publicada ($v) no es la de la etapa 1 ($V0)"; exit 2; }
echo "VERSION inicial: $v $(date -u +%FT%TZ)" | tee -a "$R/versiones.txt"
puerto=18500
# corrida <worktree> <nombre> <compuerta USD> <args...>
corrida() { W=$1; nombre=$2; gate=$3; shift 3
  if [ -f "$R/$nombre/99_resumen.txt" ]; then echo "YA EJECUTADO $nombre (se conserva, no se repite)" | tee -a "$R/presupuesto.txt"; return 0; fi
  v=$(version); [ "$v" = "$V0" ] || { echo "DETENIDO: la version del modelo cambio ($V0 -> $v)" | tee -a "$R/versiones.txt"; exit 2; }
  read usadas usd <<< "$(gastado)"; remu=$(python3 -c "print(round($MAXUSD-$usd,4))")
  echo "PRESUPUESTO antes de $nombre: cota=$usd USD en $usadas predicciones; disponible $remu (compuerta $gate)" | tee -a "$R/presupuesto.txt"
  if python3 -c "import sys;sys.exit(0 if $remu<$gate else 1)"; then echo "NO EJECUTADO $nombre: no cabe su compuerta" | tee -a "$R/presupuesto.txt"; exit 3; fi
  dk
  local red="-Dfitsense.evaluacion.k20.credencial=proxy" srv="" jto="${JAVA_TOOL_OPTIONS:-}"
  if [ "$SIMULACRO" = 1 ]; then
    puerto=$((puerto+1)); local grab="$GRABADA/${nombre}"
    python3 -I "$AQUI/servidor_replay.py" "$grab" $puerto "$R/$nombre.replay" > "$R/$nombre.replay.log" 2>&1 & srv=$!; sleep 1
    export FITSENSE_AI_BASE_URL="http://127.0.0.1:$puerto/v1/models/$OWNER_MODEL/predictions" REPLICATE_API_TOKEN=simulacro-sin-credencial
    red="-Dfitsense.evaluacion.k20.api-replicate=http://127.0.0.1:$puerto"
    jto="-Djavax.net.ssl.trustStore=/etc/ssl/certs/java/cacerts -Djavax.net.ssl.trustStoreType=JKS -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=9 -Dhttp.nonProxyHosts=localhost|127.0.0.1|127.*"
  fi
  ( cd "$W" && SHA=$(git rev-parse HEAD) && JAVA_TOOL_OPTIONS="$jto" sh ./mvnw -o -B -ntp verify -Pintegration -DskipUTs=true -Dtest=NONE \
      -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=EvaluacionK20IT -Dfitsense.evaluacion.k20=true \
      -Dfitsense.evaluacion.k20.commit=$SHA -Dfitsense.planning.policy.allow-candidates=true \
      -Dfitsense.evaluacion.k20.salida="$R/$nombre" "$@" \
      -Dfitsense.evaluacion.k20.modo=REPLICATE -Dfitsense.evaluacion.k20.prompt=v2.1 \
      -Dfitsense.evaluacion.k20.autorizacion-replicate=SI -Dfitsense.evaluacion.k20.integral-replicate=SI \
      -Dfitsense.evaluacion.k20.generacion-ia=SI $red \
      -Dfitsense.evaluacion.k20.sin-metricas=COTA_POR_TOPE \
      -Dfitsense.evaluacion.k20.tarifa-entrada-usd-millon=$TIN -Dfitsense.evaluacion.k20.tarifa-salida-usd-millon=$TOUT \
      -Dfitsense.evaluacion.k20.max-llamadas=$MAXLLAMADAS -Dfitsense.evaluacion.k20.max-usd=$remu \
      -Dfitsense.evaluacion.k20.coste-por-llamada=$RESERVA ) > "$R/$nombre.log" 2>&1
  [ -n "$srv" ] && kill $srv 2>/dev/null
  echo "RUN $nombre $(grep -E 'BUILD (SUCCESS|FAILURE)' "$R/$nombre.log") $(grep -o 'usuarios=[0-9]* llamadas=[0-9]* incidencias=[0-9]*' "$R/$nombre.log")" | tee -a "$R/presupuesto.txt"
  grep -h "llamadas_proveedor\|usd_medido\|bloqueo\|modelo_ia\|aceptacion_calidad_sesion_ia" "$R/$nombre/99_resumen.txt" "$R/$nombre/"*config* 2>/dev/null | tee -a "$R/presupuesto.txt"
}
bo="-Dfitsense.planning.policy=PLAN-REV-2.0 -Dfitsense.evaluacion.k20.integral=true -Dfitsense.evaluacion.k20.perfiles-sha256=$OSHA"
pf() { echo "-Dfitsense.evaluacion.k20.perfiles=$1/docs/FitSense/evaluacion_integral_O/cohorte/O_PERFILES.csv"; }
pp="-Dfitsense.evaluacion.k20.progresion=true"
G=O01,O04,O05,O06,O07,O08,O13,O14
# Orden ABBA, como la etapa 1. Los nombres son los de la etapa 1 (R1_A_G...) para parear con su linea base.
for rep in 1 2; do
  if [ $rep = 1 ]; then ORD="A B"; else ORD="B A"; fi
  for X in $ORD; do
    case "$SOLO_BRAZO" in *$X*) ;; *) continue;; esac
    W=$([ $X = A ] && echo "$A" || echo "$B")
    corrida "$W" R${rep}_${X}_G 3.20 $bo $(pf "$W") -Dfitsense.evaluacion.k20.solo=$G
    corrida "$W" R${rep}_${X}_P 0.75 $bo $(pf "$W") -Dfitsense.evaluacion.k20.solo=O19,O20 $pp
  done
done
echo "VERSION final: $(version) $(date -u +%FT%TZ)" | tee -a "$R/versiones.txt"
echo "GASTO TOTAL (cota): $(gastado)" | tee -a "$R/presupuesto.txt"
echo FIN_REEVAL_V28
