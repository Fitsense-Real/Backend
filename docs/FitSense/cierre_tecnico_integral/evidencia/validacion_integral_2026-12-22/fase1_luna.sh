#!/usr/bin/env bash
# Fase 1 (hora real): dos cuentas sinteticas, generacion inicial asincrona con Luna y registro de la semana.
set -uo pipefail
: "${SALIDA:?}"; mkdir -p "$SALIDA"; API="http://localhost:8099/api/v1"; TMP="$SALIDA/ultima.json"; pasos=0; fallos=0
llamar() { local m="$1" r="$2" e="$3" b="${4:-}" t="${5:-}"; local a=(-s -m 400 -o "$TMP" -w "%{http_code}" -X "$m" "$API$r" -H "Content-Type: application/json")
  [[ -n "$t" ]] && a+=(-H "Authorization: Bearer $t"); [[ -n "$b" ]] && a+=(-d "$b"); local c; c="$(curl "${a[@]}")"; pasos=$((pasos+1))
  if [[ "$c" == "$e" ]]; then echo "ok    $m $r -> $c"; else fallos=$((fallos+1)); echo "FALLO $m $r: esperado $e y fue $c $(head -c 400 "$TMP")"; fi; }
campo() { python3 -I -c "import json,sys; d=json.load(open(sys.argv[2])); print(eval(sys.argv[1]))" "$1" "$TMP"; }
comprobar() { pasos=$((pasos+1)); if [[ "$(campo "$2" 2>/dev/null)" == "True" ]]; then echo "ok    $1"; else fallos=$((fallos+1)); echo "FALLO $1 ($(head -c 300 "$TMP"))"; fi; }
ACEPTA=',"acceptedTermsVersion":"T-STG-2026-11-29","acceptedPrivacyVersion":"P-STG-2026-11-29","acceptedStudyConsentVersion":"CI-STG-2026-11-29"'
cuenta() { # nombre perfil
  local U="integral-$1@pruebas.invalid" C="Integral-$1-Kora2026"
  llamar POST /auth/register 201 "{\"email\":\"$U\",\"password\":\"$C\",\"firstName\":\"Integral\",\"lastName\":\"$1\",\"timezone\":\"America/Lima\",\"acceptsStudyParticipation\":true$ACEPTA}"
  llamar POST /auth/login 200 "{\"email\":\"$U\",\"password\":\"$C\"}"; local T; T="$(campo "d['token']")"; echo "$1 $U $C $T" >> "$SALIDA/cuentas.txt"
  llamar POST /users/me/profile 201 "{$2}" "$T"
  llamar POST /users/me/plan/generation 202 "" "$T"; local OP; OP="$(campo "d['operationId']")"
  local S=""; for i in $(seq 1 60); do sleep 10; llamar GET "/users/me/plan/generation/$OP" 200 "" "$T" >/dev/null; S="$(campo "d['status']")"; [[ "$S" =~ ^(COMPLETED|FAILED|NO_FACTIBLE)$ ]] && break; done
  cp "$TMP" "$SALIDA/operacion_$1.json"; echo "info  $1 operacion $OP -> $S"
  comprobar "$1: generacion asincrona COMPLETED" "d['status']=='COMPLETED'"
  llamar GET /users/me/plan/current 200 "" "$T"; cp "$TMP" "$SALIDA/plan1_$1.json"
  echo "info  $1 plan: origen=$(campo "d['generationSource']") modelo=$(campo "d['modelName']") semana=$(campo "d.get('weekStartDate')") entrenos=$(campo "len(d['workouts'])")"
  comprobar "$1: plan de Luna (AI, gpt-5.6-luna)" "d['generationSource']=='AI' and d['modelName']=='gpt-5.6-luna'"
}
cuenta A '"birthDate":"1994-03-01","biologicalSex":"FEMALE","heightCm":165,"currentWeightKg":62,"fitnessLevel":"BEGINNER","goalType":"GENERAL_FITNESS","goalText":"Sintetica A","trainingLocation":"HOME","daysPerWeek":3,"availableDays":[3,5,7],"equipmentCodes":["body weight","dumbbell"],"sessionMinutes":45'
cuenta B '"birthDate":"1988-07-15","biologicalSex":"MALE","heightCm":178,"currentWeightKg":80,"fitnessLevel":"INTERMEDIATE","goalType":"GAIN_MUSCLE","goalText":"Sintetica B","trainingLocation":"GYM","daysPerWeek":4,"availableDays":[2,3,5,7],"equipmentCodes":["barbell","dumbbell","cable","leverage machine","body weight"],"sessionMinutes":60'
echo "RESULTADO fase1: $pasos comprobaciones, $fallos fallos"
