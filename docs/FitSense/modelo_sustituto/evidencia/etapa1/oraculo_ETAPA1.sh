# Oraculo v1.4 (sin modificar) por ejecucion, sobre sus grupos G y P.
set -u; R=$1; ORA=$2; O=/home/user/m1m3/docs/FitSense/evaluacion_integral_O
mkdir -p "$ORA"
for ej in R1_A R1_B R2_B R2_A; do
  ds=""; for s in _G _P; do [ -f "$R/$ej$s/99_resumen.txt" ] && ds="$ds $R/$ej$s"; done
  [ -z "$ds" ] && continue
  python3 -I $O/herramientas/oraculo_integral_O_v1_4.py $O/cohorte/O_PERFILES.csv "$ORA/$ej" $ds > "$ORA/$ej.txt" 2>&1
  echo "ORACULO $ej rc=$? $(grep -o 'Aprobacion tecnica[^|]*' "$ORA/$ej.txt")"
done
