# Verificacion final SIN COSTE: pruebas de v1.5 + reevaluacion de las 10 corridas + comparacion. Solo lee tablas exportadas.
set -u
O=/home/user/ora15/docs/FitSense/evaluacion_integral_O
SP=/tmp/claude-0/-home-user-Backend/d09c390f-3587-5483-9919-ae018ac665fb/scratchpad
C=$SP/ora15/corridas; B=$SP/qins/REEVAL_B
cd $O/herramientas
python3 -I pruebas_oraculo_v1_5.py $O/cohorte/O_PERFILES.csv $SP/ora15/pruebas $B/R2_B_P $B/R1_B_G $B/R1_B_P $C/R_O_G/R_O_G $C/R_O_P/R_O_P $C/O_S_G/O_S_G $C/O_S_P/O_S_P $C/Rp_O_G/Rp_O_G $C/Rp_O_P/Rp_O_P > $SP/ora15/pruebas_salida.txt 2>&1
echo "pruebas rc=$? $(tail -1 $SP/ora15/pruebas_salida.txt)"
bash $SP/ora15/scripts/reevaluar_10.sh
python3 -I $SP/ora15/scripts/comparar_v14_v15.py $SP /home/user/cdq $SP/ora15/reeval $SP/ora15/comparacion > $SP/ora15/comparacion_salida.txt 2>&1; echo "comparar rc=$?"
python3 -I $SP/ora15/scripts/motivos_bloqueo.py $SP/ora15/reeval $SP/ora15/comparacion > /dev/null; echo "motivos rc=$?"
rm -rf $O/herramientas/__pycache__
