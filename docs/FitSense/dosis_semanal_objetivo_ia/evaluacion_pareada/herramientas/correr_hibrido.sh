# Evaluacion pareada reducida de V29: como correr_replay.sh, con el servidor HIBRIDO (solo los reintentos V29 de la semana 1 van a Luna real, con tope MAX_REAL).
# Uso: W=<worktree> GRAB=<carpeta grabada de la etapa 1> SAL=<salida> MODO=OFF|OBSERVE|ENFORCE PUERTO=<n> \
#      SOLO=<perfiles> [EXTRA="<-D...>"] bash correr_replay.sh
# - La IA del backend apunta a http://127.0.0.1:$PUERTO (FITSENSE_AI_BASE_URL) y las consultas del arnes tambien
#   (-Dfitsense.evaluacion.k20.api-replicate). La credencial es un marcador: no hay ninguna real en el proceso.
# - El proxy HTTPS de la JVM se apunta a un puerto muerto (127.0.0.1:9): cualquier salida a Internet FALLA.
# - Los indicadores autorizacion-replicate/integral-replicate/generacion-ia son compuertas del arnes para activar el
#   camino de la IA; aqui el "proveedor" es el replay local.
set -u
: "${W:?} ${GRAB:?} ${SAL:?} ${MODO:?} ${PUERTO:?} ${SOLO:?} ${MAX_REAL:?} ${UPSTREAM:?}"; EXTRA=${EXTRA:-}
AQUI=$(cd "$(dirname "$0")" && pwd)
OSHA=9b996825a6c146f156b7bd8d585a024cb1ccc44adf2054b11f1badb5de2b2106
mkdir -p "$SAL"
test -z "$(git -C "$W" status --porcelain)" || { echo "DETENIDO: $W con cambios"; exit 1; }
CA_BUNDLE=/root/.ccr/ca-bundle.crt python3 -I "$AQUI/servidor_hibrido.py" "$GRAB" "$PUERTO" "$SAL/replay" "$MAX_REAL" "$UPSTREAM" > "$SAL/replay.log" 2>&1 &
SRV=$!; sleep 1
docker info >/dev/null 2>&1 || { echo "DETENIDO: docker no responde"; kill $SRV; exit 1; }
SHA=$(git -C "$W" rev-parse HEAD)
echo "W=$W SHA=$SHA GRAB=$GRAB MODO=$MODO MODO29=${MODO29:-OFF} SOLO=$SOLO EXTRA=$EXTRA" > "$SAL/config_replay.txt"
( cd "$W" && env -u HTTPS_PROXY -u https_proxy -u HTTP_PROXY -u http_proxy \
    JAVA_TOOL_OPTIONS="-Djavax.net.ssl.trustStore=/etc/ssl/certs/java/cacerts -Djavax.net.ssl.trustStoreType=JKS -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=9 -Dhttp.nonProxyHosts=localhost|127.0.0.1|127.*" \
    FITSENSE_AI_BASE_URL="http://127.0.0.1:$PUERTO/v1/models/openai/gpt-5.6-luna/predictions" \
    FITSENSE_AI_MODEL=gpt-5.6-luna \
    FITSENSE_AI_COST_INPUT_USD_PER_MILLION=1.00 FITSENSE_AI_COST_OUTPUT_USD_PER_MILLION=6.00 \
    FITSENSE_AI_SESSION_QUALITY="$MODO" FITSENSE_AI_WEEKLY_DOSE="${MODO29:-OFF}" \
    REPLICATE_API_TOKEN=replay-local-sin-credencial \
    sh ./mvnw -o -B -ntp verify -Pintegration -DskipUTs=true -Dtest=NONE \
      -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=EvaluacionK20IT -Dfitsense.evaluacion.k20=true \
      -Dfitsense.evaluacion.k20.commit=$SHA -Dfitsense.planning.policy.allow-candidates=true \
      -Dfitsense.evaluacion.k20.salida="$SAL/k20" \
      -Dfitsense.planning.policy=PLAN-REV-2.0 -Dfitsense.evaluacion.k20.integral=true \
      -Dfitsense.evaluacion.k20.perfiles-sha256=$OSHA \
      -Dfitsense.evaluacion.k20.perfiles="$W/docs/FitSense/evaluacion_integral_O/cohorte/O_PERFILES.csv" \
      -Dfitsense.evaluacion.k20.solo=$SOLO $EXTRA \
      -Dfitsense.evaluacion.k20.modo=REPLICATE -Dfitsense.evaluacion.k20.prompt=v2.1 \
      -Dfitsense.evaluacion.k20.autorizacion-replicate=SI -Dfitsense.evaluacion.k20.integral-replicate=SI \
      -Dfitsense.evaluacion.k20.generacion-ia=SI \
      -Dfitsense.evaluacion.k20.api-replicate=http://127.0.0.1:$PUERTO \
      -Dfitsense.evaluacion.k20.sin-metricas=COTA_POR_TOPE \
      -Dfitsense.evaluacion.k20.tarifa-entrada-usd-millon=1.00 -Dfitsense.evaluacion.k20.tarifa-salida-usd-millon=6.00 \
      -Dfitsense.evaluacion.k20.max-llamadas=60 -Dfitsense.evaluacion.k20.max-usd=100 \
      -Dfitsense.evaluacion.k20.coste-por-llamada=0.40 ) > "$SAL/maven.log" 2>&1
RC=$?
kill $SRV 2>/dev/null
echo "FIN rc=$RC $(grep -E 'BUILD (SUCCESS|FAILURE)' "$SAL/maven.log" | tail -1)"
cut -d, -f4 "$SAL/replay/peticiones.csv" | tail -n +2 | sort | uniq -c
