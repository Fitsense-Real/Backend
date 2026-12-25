# EVALUACION PAREADA REDUCIDA DE V29 CON gpt-5.6-luna REAL (orden del 24/12/2026). NO SE EJECUTA SIN CONFIRMO=SI.
# Brazo OFF: las propuestas grabadas de la etapa 1 (mismo modelo 243bda86...; el replay en OBSERVE ya dio 20/20 identicos).
# Brazo ENFORCE: el mismo replay; SOLO los reintentos V29 de la generacion de la semana 1 van a Luna real.
# Topes duros por celda (servidor hibrido): predicciones reales y USD por cota (peor caso), medidos en la prueba en seco.
# Suma de topes: 28 predicciones y USD 5,50. V28 en OFF en los dos brazos (aislar V29).
# Uso: CONFIRMO=SI E=<carpeta R etapa 1> W=<worktree> RES=<salida> bash todas_eval.sh
set -u
: "${E:?} ${W:?} ${RES:?}"
[ "${CONFIRMO:-}" = SI ] || { echo "DETENIDO: falta CONFIRMO=SI (llamadas pagadas)"; exit 1; }
AQUI=$(cd "$(dirname "$0")" && pwd)
G=O01,O04,O05,O06,O07,O08,O13,O14; P=O19,O20; PP="-Dfitsense.evaluacion.k20.progresion=true"
puerto=18800
while read -r CELDA SOLO MAXR MAXU EXTRA; do
  SAL=$RES/ENFORCE_${CELDA}
  [ -f "$SAL/replay/reales.csv" ] && { echo "YA $SAL (no se repite: no se gasta dos veces)"; continue; }
  puerto=$((puerto+1))
  echo "== ENFORCE $CELDA tope=$MAXR pred / USD $MAXU $(date -u +%T)"
  MAX_USD_REAL=$MAXU W=$W GRAB=$E/$CELDA SAL=$SAL MODO=OFF MODO29=ENFORCE PUERTO=$puerto SOLO=$SOLO EXTRA="$EXTRA" \
    MAX_REAL=$MAXR UPSTREAM=https://api.replicate.com bash "$AQUI/correr_hibrido.sh"
  cat "$SAL/replay/reales.csv"
done <<LISTA
R1_B_G $G 10 1.95
R1_B_P $P 2 0.45 $PP
R2_B_G $G 14 2.60
R2_B_P $P 2 0.45 $PP
LISTA
echo FIN_EVAL
