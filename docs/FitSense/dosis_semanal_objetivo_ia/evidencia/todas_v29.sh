# Las 4 celdas del brazo B de la etapa 1 (gpt-5.6-luna grabado) contra el replay local: SIN RED Y SIN COSTE.
# V28 en OFF (aislar V29). MODO29 = OBSERVE (no cambia nada: identidad con lo grabado) y ENFORCE (peor caso: la IA no corrige).
# Uso: E=<carpeta R de la etapa 1> W=<worktree con V29> RES=<salida> bash todas_v29.sh
set -u
: "${E:?} ${W:?} ${RES:?}"
AQUI=$(cd "$(dirname "$0")" && pwd)
G=O01,O04,O05,O06,O07,O08,O13,O14; P=O19,O20; PP="-Dfitsense.evaluacion.k20.progresion=true"
puerto=18520
for MODO29 in OBSERVE ENFORCE; do
  while read -r CELDA SOLO EXTRA; do
    SAL=$RES/${MODO29}_${CELDA}
    [ -f "$SAL/comparacion.json" ] && { echo "YA $SAL"; continue; }
    rm -rf "$SAL"; puerto=$((puerto+1))
    echo "== $MODO29 $CELDA $(date -u +%T)"
    W=$W GRAB=$E/$CELDA SAL=$SAL MODO=OFF MODO29=$MODO29 PUERTO=$puerto SOLO=$SOLO EXTRA="$EXTRA" bash "$AQUI/correr_replay.sh"
    python3 -I "$AQUI/comparar_replay.py" $E/$CELDA $SAL/k20 $SOLO $SAL/comparacion.json | tail -n 20
  done <<LISTA
R1_B_G $G
R2_B_G $G
R1_B_P $P $PP
R2_B_P $P $PP
LISTA
done
echo FIN_TODAS
