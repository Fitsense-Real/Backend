#!/usr/bin/env bash
# =====================================================================================================================
# PRUEBA REAL DE RESEND (recuperacion de contrasena de Kora), para ejecutar desde TU computadora.
#
#  - Backend local (perfil local-dev) contra un PostgreSQL DESECHABLE en Docker (puerto 55432), que se borra al final.
#    LocalProfileGuard impide arrancar contra Neon o cualquier base remota; ademas se vacian SPRING_DATASOURCE_* y
#    DB_PASSWORD. No se toca ninguna cuenta real.
#  - Envio REAL por Resend desde no-reply@koralabs.fit, solo al buzon de prueba que indiques (BUZON_PRUEBA).
#  - La API key se lee de FITSENSE_MAIL_API_KEY o se pide sin mostrarla. Nunca se imprime ni se guarda. Usa una clave de
#    Resend con permiso "Sending access" limitada al dominio koralabs.fit.
#
# Uso (desde la raiz del repositorio Backend, con Docker y Java 21):
#   export BUZON_PRUEBA="tu-buzon-de-prueba@ejemplo.com"
#   bash docs/FitSense/integracion_final_estudio/prueba_real_resend.sh
#
# Consume 1 envio de Resend por ejecucion (2 si repites la solicitud). Requisitos: docker, java 21, curl.
# =====================================================================================================================
set -euo pipefail

: "${BUZON_PRUEBA:?Define BUZON_PRUEBA con un buzon de prueba bajo tu control (nunca el de un participante)}"
if [ -z "${FITSENSE_MAIL_API_KEY:-}" ]; then
  read -r -s -p "API key de Resend (no se muestra): " FITSENSE_MAIL_API_KEY
  echo
fi
[ -n "$FITSENSE_MAIL_API_KEY" ] || { echo "Falta la API key."; exit 1; }

PUERTO_API="${PUERTO_API:-8089}"
PUERTO_BD=55432
CONTENEDOR="kora-prueba-resend-$$"
DIR="$(mktemp -d)"
LOG="$DIR/backend.log"
API="http://127.0.0.1:$PUERTO_API/api/v1"
CLAVE_INICIAL="Prueba-Inicial-$RANDOM-x9"
CLAVE_NUEVA="Prueba-Nueva-$RANDOM-k7"
PID=""
declare -a RESULTADOS=()

limpiar() {
  [ -n "$PID" ] && kill "$PID" 2>/dev/null || true
  docker rm -f "$CONTENEDOR" >/dev/null 2>&1 || true
}
trap limpiar EXIT

anotar() { RESULTADOS+=("$1 | $2"); echo "  [$1] $2"; }

echo "1/7 PostgreSQL desechable en el puerto $PUERTO_BD..."
docker run -d --rm --name "$CONTENEDOR" -e POSTGRES_DB=kora_prueba_resend -e POSTGRES_USER=fitsense \
  -e POSTGRES_PASSWORD=solo-prueba-resend -p "127.0.0.1:$PUERTO_BD:5432" postgres:16-alpine >/dev/null
until docker exec "$CONTENEDOR" pg_isready -U fitsense -d kora_prueba_resend >/dev/null 2>&1; do sleep 1; done

echo "2/7 Compilando el backend (sin pruebas)..."
./mvnw -q -DskipTests package
JAR="$(ls target/fitsense-backend-*.jar | grep -v plain | head -1)"

echo "3/7 Arrancando el backend con Resend REAL (log en $LOG)..."
(
  unset SPRING_DATASOURCE_URL SPRING_DATASOURCE_USERNAME SPRING_DATASOURCE_PASSWORD DB_PASSWORD
  export SPRING_PROFILES_ACTIVE=local-dev
  export LOCAL_DB_URL="jdbc:postgresql://127.0.0.1:$PUERTO_BD/kora_prueba_resend"
  export LOCAL_DB_USER=fitsense LOCAL_DB_PASSWORD=solo-prueba-resend
  export SERVER_PORT="$PUERTO_API"
  export FITSENSE_PASSWORD_RESET_DELIVERY=email
  export FITSENSE_MAIL_TRANSPORT=resend
  export FITSENSE_MAIL_FROM=no-reply@koralabs.fit
  export FITSENSE_MAIL_FROM_NAME=Kora
  export FITSENSE_MAIL_REPLY_TO=support@koralabs.fit
  export FITSENSE_MAIL_API_KEY
  exec java -jar "$JAR"
) >"$LOG" 2>&1 &
PID=$!
for _ in $(seq 1 120); do
  curl -fs "http://127.0.0.1:$PUERTO_API/actuator/health" >/dev/null 2>&1 && break
  kill -0 "$PID" 2>/dev/null || { echo "El backend no arranco. Revisa $LOG"; exit 1; }
  sleep 2
done

echo "4/7 Cuenta SINTETICA con el buzon de prueba y sesion inicial..."
codigo_http() { curl -s -o "$DIR/r.json" -w "%{http_code}" "$@"; }
json() { curl -s -H "Content-Type: application/json" "$@"; }
[ "$(codigo_http -H 'Content-Type: application/json' -X POST "$API/auth/register" -d "{\"email\":\"$BUZON_PRUEBA\",\"password\":\"$CLAVE_INICIAL\",\"firstName\":\"Prueba\",\"lastName\":\"Resend\",\"timezone\":\"America/Lima\",\"acceptsStudyParticipation\":false}")" = "201" ] \
  || { echo "El registro sintetico fallo: $(cat "$DIR/r.json")"; exit 1; }
JWT_ANTIGUO="$(json -X POST "$API/auth/login" -d "{\"email\":\"$BUZON_PRUEBA\",\"password\":\"$CLAVE_INICIAL\"}" | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')"

echo "5/7 Solicitando el codigo (envio REAL por Resend)..."
ESTADO="$(codigo_http -H 'Content-Type: application/json' -X POST "$API/auth/password-reset/request" -d "{\"email\":\"$BUZON_PRUEBA\"}")"
[ "$ESTADO" = "202" ] && anotar OK "la API responde 202 (solicitud aceptada, que NO es lo mismo que correo entregado)" || anotar FALLO "la API respondio $ESTADO"
for _ in $(seq 1 30); do grep -qE "CORREO_(ENVIADO|NO_ENVIADO)" "$LOG" && break; sleep 1; done
if grep -q "CORREO_ENVIADO tipo=RECUPERACION_CONTRASENA transporte=resend" "$LOG"; then
  anotar OK "Resend ACEPTO el envio: $(grep -o 'id_proveedor=[^ ]*' "$LOG" | tail -1) (buscalo en el panel de Resend > Emails)"
else
  anotar FALLO "Resend no acepto el envio: $(grep -o 'causa=[^ ]* [^ ]* [^ ]*' "$LOG" | tail -1)"
  echo "Revisa la clave, el dominio verificado y el remitente. Log: $LOG"; exit 1
fi

echo
echo "6/7 Revisa AHORA el buzon $BUZON_PRUEBA (y la carpeta de spam) y comprueba:"
echo "    - remitente: Kora <no-reply@koralabs.fit>; responder a: support@koralabs.fit"
echo "    - asunto: «Recuperación de contraseña — Kora»; el contenido se ve bien y el código se copia entero"
read -r -p "    ¿Llego el correo y se ve correctamente? (s/n): " LLEGO
[ "$LLEGO" = "s" ] && anotar OK "el correo llego al buzon de prueba y se ve correctamente (comprobado por la persona)" \
  || anotar FALLO "el correo no llego o no se ve bien (comprobado por la persona)"
read -r -p "    Pega el código recibido: " CODIGO

echo "7/7 Usando el codigo..."
ESTADO="$(codigo_http -H 'Content-Type: application/json' -X POST "$API/auth/password-reset/confirm" -d "{\"token\":\"$CODIGO\",\"newPassword\":\"$CLAVE_NUEVA\"}")"
[ "$ESTADO" = "204" ] && anotar OK "el codigo recibido funciono (204)" || anotar FALLO "confirmar respondio $ESTADO"
ESTADO="$(codigo_http -H 'Content-Type: application/json' -X POST "$API/auth/login" -d "{\"email\":\"$BUZON_PRUEBA\",\"password\":\"$CLAVE_NUEVA\"}")"
[ "$ESTADO" = "200" ] && anotar OK "la contrasena se actualizo (login con la nueva: 200)" || anotar FALLO "login con la nueva: $ESTADO"
ESTADO="$(codigo_http -H 'Content-Type: application/json' -X POST "$API/auth/login" -d "{\"email\":\"$BUZON_PRUEBA\",\"password\":\"$CLAVE_INICIAL\"}")"
[ "$ESTADO" = "401" ] && anotar OK "la contrasena anterior ya no entra (401)" || anotar FALLO "login con la anterior: $ESTADO"
ESTADO="$(codigo_http -H "Authorization: Bearer $JWT_ANTIGUO" "$API/users/me")"
[ "$ESTADO" = "401" ] && anotar OK "la sesion anterior quedo revocada (401)" || anotar FALLO "sesion anterior: $ESTADO"
ESTADO="$(codigo_http -H 'Content-Type: application/json' -X POST "$API/auth/password-reset/confirm" -d "{\"token\":\"$CODIGO\",\"newPassword\":\"Otra-Clave-$RANDOM-z3\"}")"
[ "$ESTADO" = "400" ] && anotar OK "el codigo ya utilizado no vuelve a funcionar (400)" || anotar FALLO "reutilizar el codigo: $ESTADO"
if grep -qF -- "$FITSENSE_MAIL_API_KEY" "$LOG"; then anotar FALLO "la API key aparece en el log"; else anotar OK "la API key no aparece en el log"; fi
if grep -qF -- "$CODIGO" "$LOG"; then anotar FALLO "el codigo aparece en el log"; else anotar OK "el codigo no aparece en el log"; fi

echo
echo "================ RESULTADO (copia este bloque en el informe; no contiene secretos) ================"
echo "fecha_utc=$(date -u +%Y-%m-%dT%H:%M:%SZ) commit=$(git rev-parse --short HEAD 2>/dev/null || echo -)"
printf '%s\n' "${RESULTADOS[@]}"
echo "==================================================================================================="
echo "La base desechable y el backend se detienen ahora. Log local: $LOG"
