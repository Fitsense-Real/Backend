# Reevaluacion SIN COSTE de las 10 corridas con el oraculo v1.4 (congelado) y v1.5. Solo lee tablas exportadas.
set -u
O=/home/user/ora15/docs/FitSense/evaluacion_integral_O
SP=/tmp/claude-0/-home-user-Backend/d09c390f-3587-5483-9919-ae018ac665fb/scratchpad
C=$SP/ora15/corridas; E1=$SP/etapa1/R; B=$SP/qins/REEVAL_B; OUT=$SP/ora15/reeval
declare -A RUN=(
  [GRA_R1]="$C/GRA_R1_G/GRA_R1_G $C/GRA_R1_P/GRA_R1_P"
  [GRA_R2]="$C/GRA_R2_G/GRA_R2_G $C/GRA_R2_P/GRA_R2_P"
  [R_O]="$C/R_O_G/R_O_G $C/R_O_P/R_O_P"
  [Rp_O]="$C/Rp_O_G/Rp_O_G $C/Rp_O_P/Rp_O_P"
  [E1_R1_A]="$E1/R1_A_G $E1/R1_A_P" [E1_R1_B]="$E1/R1_B_G $E1/R1_B_P"
  [E1_R2_A]="$E1/R2_A_G $E1/R2_A_P" [E1_R2_B]="$E1/R2_B_G $E1/R2_B_P"
  [Bp_R1_B]="$B/R1_B_G $B/R1_B_P" [Bp_R2_B]="$B/R2_B_G $B/R2_B_P")
for n in GRA_R1 GRA_R2 R_O Rp_O E1_R1_A E1_R1_B E1_R2_A E1_R2_B Bp_R1_B Bp_R2_B; do
  for v in 4 5; do
    d=$OUT/v1_$v/$n; mkdir -p $d
    python3 -I $O/herramientas/oraculo_integral_O_v1_$v.py $O/cohorte/O_PERFILES.csv $d ${RUN[$n]} > $d.txt 2>&1
    echo "$n v1.$v rc=$? $(grep -o 'Aprobacion tecnica[^|]*' $d.txt | sed 's/.*: //')"
  done
done
