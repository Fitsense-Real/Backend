#!/usr/bin/env bash
# Ensayo LOCAL de staging (cierre tecnico, 19/12/2026). Sin red externa, sin Replicate real y sin coste.
#   JAR=<ruta al jar de generation> SALIDA=<carpeta> [IA_ENSAYO=false] bash ensayo_staging_local.sh   (por omision IA encendida)
# - PostgreSQL 16 desechable (Docker) y base vacia: Flyway V1..V66 como en el primer despliegue de Render.
# - Perfil prod con las variables que se proponen para staging (luna + V28 OBSERVE + sonda al arrancar).
# - Replicate FALSO en 127.0.0.1 que responde 404 (modelo retirado): la generacion debe caer al motor de reglas, y la
#   observabilidad debe avisar (MODELO_NO_DISPONIBLE, REPLICATE_RECHAZO_DEFINITIVO, origen de planes en el panel).
# - Usuarios sinteticos @pruebas.invalid. Unica desviacion del entorno real: HTTP local con X-Forwarded-Proto: https.
set -uo pipefail
: "${JAR:?}" "${SALIDA:?}"
mkdir -p "$SALIDA"; AQUI="$(cd "$(dirname "$0")" && pwd)"
PG=55432; IA=18099; APP=18080; API="http://127.0.0.1:$APP/api/v1"
CLAVE_BD="ensayo-$(date +%s)"; JWT="$(head -c 48 /dev/urandom | base64 | tr -d '\n/+=')"
TMP="$SALIDA/ultima_respuesta.json"; : > "$SALIDA/replicate_falso.log"
limpiar() { kill "${PID_APP:-0}" "${PID_IA:-0}" 2>/dev/null; docker rm -f kora-ensayo-pg >/dev/null 2>&1; }
trap limpiar EXIT

docker run -d --name kora-ensayo-pg -e POSTGRES_DB=kora_staging -e POSTGRES_USER=kora -e POSTGRES_PASSWORD="$CLAVE_BD" \
  -p 127.0.0.1:$PG:5432 postgres:16-alpine >/dev/null
for i in $(seq 1 30); do docker exec kora-ensayo-pg pg_isready -U kora -d kora_staging >/dev/null 2>&1 && break; sleep 1; done
python3 -I "$AQUI/replicate_falso.py" $IA retirado "$SALIDA/replicate_falso.log" & PID_IA=$!

env -i PATH="$PATH" HOME="$HOME" TZ=UTC SPRING_PROFILES_ACTIVE=prod SERVER_PORT=$APP \
  SPRING_DATASOURCE_URL="jdbc:postgresql://127.0.0.1:$PG/kora_staging" SPRING_DATASOURCE_USERNAME=kora DB_PASSWORD="$CLAVE_BD" \
  JWT_SECRET="$JWT" FITSENSE_FLYWAY_MIGRATE=true \
  FITSENSE_AI_ENABLED="${IA_ENSAYO:-true}" REPLICATE_API_TOKEN=token-ficticio-del-ensayo \
  FITSENSE_AI_BASE_URL="http://127.0.0.1:$IA/v1/models/openai/gpt-5.6-luna/predictions" FITSENSE_AI_MODEL=gpt-5.6-luna \
  FITSENSE_AI_SESSION_QUALITY=OBSERVE FITSENSE_AI_AVAILABILITY_PROBE_ON_STARTUP=true \
  java -jar "$JAR" > "$SALIDA/backend.log" 2>&1 & PID_APP=$!
for i in $(seq 1 120); do
  [ "$(curl -s -o /dev/null -w '%{http_code}' -H 'X-Forwarded-Proto: https' http://127.0.0.1:$APP/actuator/health)" = 200 ] && break
  kill -0 $PID_APP 2>/dev/null || { echo "EL BACKEND NO ARRANCO"; tail -40 "$SALIDA/backend.log"; exit 1; }; sleep 2
done
echo "arranque: $(grep -o 'Started FitsenseApplication in [0-9.]* seconds' "$SALIDA/backend.log")"

sql() { docker exec kora-ensayo-pg psql -U kora -d kora_staging -At -c "$1"; }
echo "flyway: ultima=$(sql "SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank DESC LIMIT 1") aplicadas=$(sql "SELECT count(*) FROM flyway_schema_history WHERE success") fallidas=$(sql "SELECT count(*) FROM flyway_schema_history WHERE NOT success")"

pasos=0; fallos=0
llamar() { # metodo ruta codigo_esperado [cuerpo] [token]
  local m="$1" r="$2" esperado="$3" cuerpo="${4:-}" token="${5:-}"
  local args=(-s -o "$TMP" -w "%{http_code}" -X "$m" "$API$r" -H "Content-Type: application/json" -H "X-Forwarded-Proto: https")
  [[ -n "$token" ]] && args+=(-H "Authorization: Bearer $token")
  [[ -n "$cuerpo" ]] && args+=(-d "$cuerpo")
  local codigo; codigo="$(curl "${args[@]}")"
  pasos=$((pasos + 1))
  if [[ "$codigo" == "$esperado" ]]; then echo "ok    $m $r -> $codigo"; else fallos=$((fallos + 1)); echo "FALLO $m $r: esperado $esperado y fue $codigo $(head -c 300 "$TMP")"; fi
}
campo() { python3 -I -c "import json,sys; d=json.load(open(sys.argv[2])); print(eval(sys.argv[1]))" "$1" "$TMP"; }

USUARIO="ensayo-staging-$(date +%s)@pruebas.invalid"; ADMIN="ensayo-admin-$(date +%s)@pruebas.invalid"; CLAVE="ClaveSegura123"
REG='"password":"'$CLAVE'","firstName":"Ensayo","lastName":"Staging","timezone":"America/Lima","acceptsStudyParticipation":true'
llamar POST /auth/register 201 "{\"email\":\"$USUARIO\",$REG}"
llamar POST /auth/login 200 "{\"email\":\"$USUARIO\",\"password\":\"$CLAVE\"}"; TOKEN="$(campo "d['token']")"
llamar GET /users/me/consents 200 "" "$TOKEN"; cp "$TMP" "$SALIDA/consents.json"
PERFIL='"birthDate":"1994-03-01","biologicalSex":"FEMALE","heightCm":165,"currentWeightKg":62,"fitnessLevel":"BEGINNER","goalType":"GENERAL_FITNESS","goalText":"Ensayo","trainingLocation":"HOME","daysPerWeek":3,"availableDays":[1,3,5],"equipmentCodes":["body weight","dumbbell"],"sessionMinutes":45'
llamar POST /users/me/profile 201 "{$PERFIL}" "$TOKEN"
llamar POST /users/me/plan/generate 201 "" "$TOKEN"
llamar GET /users/me/plan/current 200 "" "$TOKEN"; cp "$TMP" "$SALIDA/plan_actual.json"
W="$(campo "d['workouts'][0]['plannedWorkoutId']")"; PE="$(campo "d['workouts'][0]['exercises'][0]['plannedExerciseId']")"
W2="$(campo "d['workouts'][1]['plannedWorkoutId']")"
llamar POST "/workouts/$W/start" 201 "" "$TOKEN"; S="$(campo "d['sessionId']")"
llamar PUT "/sessions/$S/exercises/$PE" 200 '{"actualSets":0,"skipReason":"PAIN_OR_DISCOMFORT"}' "$TOKEN"
llamar POST "/sessions/$S/finish" 200 '{"sessionRpe":6,"satisfaction":4}' "$TOKEN"
llamar POST "/workouts/$W2/skip" 204 '{"reason":"LACK_OF_TIME","lackOfTimeContext":"IMPREVISTO"}' "$TOKEN"
llamar GET /users/me/pain-exclusions 200 "" "$TOKEN"; cp "$TMP" "$SALIDA/exclusiones_dolor.json"
llamar GET /users/me/plan/adaptations 200 "" "$TOKEN"

llamar POST /auth/register 201 "{\"email\":\"$ADMIN\",$REG}"
sql "UPDATE users SET role='ADMIN' WHERE email='$ADMIN'" >/dev/null
llamar POST /auth/login 200 "{\"email\":\"$ADMIN\",\"password\":\"$CLAVE\"}"; TA="$(campo "d['token']")"
llamar GET /admin/operations 200 "" "$TA"; cp "$TMP" "$SALIDA/admin_operations.json"
llamar GET /users/me/plan/current 401 "" "token-invalido"

echo "--- base"
sql "SELECT 'plan', generation_source, coalesce(model_name,'-'), count(*) FROM weekly_training_plans GROUP BY 2,3"
sql "SELECT 'operacion', operation_type, status, count(*) FROM plan_generation_operations GROUP BY 2,3" 2>/dev/null
echo "--- registros del backend"
for k in 'ALERTA_OPERATIVA tipo=MODELO_NO_DISPONIBLE' REPLICATE_RECHAZO_DEFINITIVO 'GENERACION_TIEMPOS' 'IA_NO_INVOCADA' CALIDAD_SESION_IA PROGRESION_SIN_PASO 'ERROR'; do
  echo "$k: $(grep -c "$k" "$SALIDA/backend.log")"; done
grep -m3 -E "MODELO_NO_DISPONIBLE|REPLICATE_RECHAZO_DEFINITIVO|GENERACION_TIEMPOS" "$SALIDA/backend.log" | cut -c1-400
echo "--- replicate falso (metodo ruta codigo)"; sort "$SALIDA/replicate_falso.log" | uniq -c
echo "--- correos o tokens en el log: $(grep -cE '@pruebas\.invalid|token-ficticio|Bearer ' "$SALIDA/backend.log")"
echo "RESULTADO: $pasos llamadas, $fallos fallos"
