# Las 10 celdas QINS de la etapa 1 (7 ejecuciones grabadas) en OFF y en ENFORCE, contra el replay local (sin coste).
# Uso: E=<carpeta R de la etapa 1> A=<worktree PR-1.7 + V28> B=<worktree PR-1.8 + V28, integracion local> \
#      RES=<salida> bash todas.sh
set -u
: "${E:?} ${A:?} ${B:?} ${RES:?}"
AQUI=$(cd "$(dirname "$0")" && pwd)
PP="-Dfitsense.evaluacion.k20.progresion=true"
puerto=18410
for MODO in OFF ENFORCE; do
  while read -r GRUPO W SOLO EXTRA; do
    SAL=$RES/${MODO}_${GRUPO}
    [ -f "$SAL/comparacion.json" ] && { echo "YA $SAL"; continue; }
    rm -rf "$SAL"; puerto=$((puerto+1))
    echo "== $MODO $GRUPO $SOLO $(date -u +%T)"
    W=$W GRAB=$E/$GRUPO SAL=$SAL MODO=$MODO PUERTO=$puerto SOLO=$SOLO EXTRA="$EXTRA" bash "$AQUI/correr_replay.sh"
    python3 -I "$AQUI/comparar_replay.py" $E/$GRUPO $SAL/k20 $SOLO $SAL/comparacion.json
  done <<LISTA
R1_A_G $A O01,O07
R1_A_P $A O20 $PP
R1_B_G $B O01
R2_A_G $A O07
R2_A_P $A O20 $PP
R2_B_G $B O05,O07,O13
R2_B_P $B O20 $PP
LISTA
done
echo FIN_TODAS
