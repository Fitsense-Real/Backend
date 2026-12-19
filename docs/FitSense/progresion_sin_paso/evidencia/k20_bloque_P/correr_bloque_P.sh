#!/bin/bash
# Bloque P (O15-O20, progresion encendida), modos DETERMINISTA y SIMULADA: gratuitos, sin red.
S=$1; for wt in cierre prog; do
  cd /home/user/$wt; SHA=$(git rev-parse HEAD)
  O=$PWD/docs/FitSense/evaluacion_integral_O/cohorte/O_PERFILES.csv; OSHA=9b996825a6c146f156b7bd8d585a024cb1ccc44adf2054b11f1badb5de2b2106
  for modo in DETERMINISTA SIMULADA; do
    extra=""; [ $modo = SIMULADA ] && extra="-Dfitsense.evaluacion.k20.prompt=v2.1"
    sh ./mvnw -o -B -ntp verify -Pintegration -DskipUTs=true -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=EvaluacionK20IT \
      -Dfitsense.evaluacion.k20=true -Dfitsense.evaluacion.k20.commit=$SHA -Dfitsense.planning.policy.allow-candidates=true \
      -Dfitsense.planning.policy=PLAN-REV-2.0 -Dfitsense.evaluacion.k20.integral=true -Dfitsense.evaluacion.k20.perfiles=$O \
      -Dfitsense.evaluacion.k20.perfiles-sha256=$OSHA -Dfitsense.evaluacion.k20.modo=$modo $extra \
      -Dfitsense.evaluacion.k20.solo=O15,O16,O17,O18,O19,O20 -Dfitsense.evaluacion.k20.progresion=true \
      -Dfitsense.evaluacion.k20.salida=$S/${wt}_$modo > $S/${wt}_$modo.log 2>&1
    echo "$wt $modo exit=$? $(grep -E 'BUILD (SUCCESS|FAILURE)' $S/${wt}_$modo.log) $(grep -o 'usuarios=[0-9]* llamadas=[0-9]* incidencias=[0-9]*' $S/${wt}_$modo.log | tail -1)"
  done
done
echo FIN
