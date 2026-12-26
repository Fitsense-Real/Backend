#!/usr/bin/env bash
# Validacion funcional de staging (Render, kora-backend-staging) con cuentas sinteticas @pruebas.invalid. Sin coste.
set -uo pipefail
: "${SALIDA:?}"; mkdir -p "$SALIDA"
BASE="https://kora-backend-staging.onrender.com"; API="$BASE/api/v1"; TMP="$SALIDA/ultima.json"
pasos=0; fallos=0
llamar() { # metodo ruta esperado [cuerpo] [token]
  local m="$1" r="$2" esperado="$3" cuerpo="${4:-}" token="${5:-}"
  local args=(-s -m 120 -o "$TMP" -w "%{http_code}" -X "$m" "$API$r" -H "Content-Type: application/json")
  [[ -n "$token" ]] && args+=(-H "Authorization: Bearer $token")
  [[ -n "$cuerpo" ]] && args+=(-d "$cuerpo")
  local c; c="$(curl "${args[@]}")"; pasos=$((pasos+1))
  if [[ "$c" == "$esperado" ]]; then echo "ok    $m $r -> $c"; else fallos=$((fallos+1)); echo "FALLO $m $r: esperado $esperado y fue $c $(head -c 300 "$TMP")"; fi
}
campo() { python3 -I -c "import json,sys; d=json.load(open(sys.argv[2])); print(eval(sys.argv[1]))" "$1" "$TMP"; }
comprobar() { # descripcion expresion_python_sobre_d
  pasos=$((pasos+1)); if [[ "$(campo "$2")" == "True" ]]; then echo "ok    $1"; else fallos=$((fallos+1)); echo "FALLO $1 ($(campo "$2" 2>&1 | head -c 200))"; fi
}
H="$(curl -s -m 180 -o "$TMP" -w '%{http_code}' "$BASE/actuator/health")"; pasos=$((pasos+1))
[[ "$H" == 200 ]] && echo "ok    health -> 200 $(cat "$TMP")" || { fallos=$((fallos+1)); echo "FALLO health $H"; }
P="$(curl -s -m 30 -o /dev/null -w '%{http_code}' "http://kora-backend-staging.onrender.com/api/v1/legal-documents")"; echo "info  http:// -> $P (Render redirige o HTTPS obligatorio)"

llamar GET /legal-documents 200; cp "$TMP" "$SALIDA/legal_documents.json"
comprobar "nuevo commit: aceptacion obligatoria en STAGING (enforcedOnSignup=true)" "d['enforcedOnSignup']==True"
comprobar "nuevo commit: registro abierto en STAGING (registrationOpen=true)" "d.get('registrationOpen')==True"
comprobar "documentos del panel sin cambios (T-STG, P-STG, CI-STG)" "sorted(x['version'] for x in d['documents'])==['CI-STG-2026-11-29','P-STG-2026-11-29','T-STG-2026-11-29']"
VT="$(campo "[x['version'] for x in d['documents'] if x['type']=='TERMS_OF_SERVICE'][0]")"
VP="$(campo "[x['version'] for x in d['documents'] if x['type']=='PRIVACY_POLICY'][0]")"
VC="$(campo "[x['version'] for x in d['documents'] if x['type']=='STUDY_PARTICIPATION'][0]")"

T="$(date +%s)"; U="val-staging-$T@pruebas.invalid"; CLAVE="ClaveSegura123"
REG='"password":"'$CLAVE'","firstName":"Validacion","lastName":"Staging","timezone":"America/Lima","acceptsStudyParticipation":true'
ACEPTA=',"acceptedTermsVersion":"'$VT'","acceptedPrivacyVersion":"'$VP'","acceptedStudyConsentVersion":"'$VC'"'
llamar POST /auth/register 422 "{\"email\":\"sin-version-$T@pruebas.invalid\",$REG}"
comprobar "sin aceptar los documentos: CONSENTIMIENTO_REQUERIDO" "d['details'][0]=='CONSENTIMIENTO_REQUERIDO'"
llamar POST /auth/register 201 "{\"email\":\"$U\",$REG$ACEPTA}"
llamar POST /auth/register 422 "{\"email\":\"$U\",$REG$ACEPTA}"
llamar POST /auth/login 401 "{\"email\":\"$U\",\"password\":\"ClaveIncorrecta999\"}"
llamar POST /auth/login 200 "{\"email\":\"$U\",\"password\":\"$CLAVE\"}"; TOKEN="$(campo "d['token']")"
llamar GET /users/me/plan/current 401 "" "token-invalido"
llamar GET /users/me/plan/current 401
llamar GET /users/me/consents 200 "" "$TOKEN"; cp "$TMP" "$SALIDA/consents.json"
comprobar "D6 inactivo: sin reconsentimiento pendiente (NOT_REQUIRED con consentimiento valido)" "d['studyReconsent']['status']!='PENDING' and d['studyReconsent']['requiredSince'] is None"
comprobar "consentimiento informado aceptado con CASILLA_REGISTRO y la version CI-STG" "any(h['type']=='STUDY_PARTICIPATION' and h['documentVersion']==\"$VC\" and h.get('affirmativeAction')=='CASILLA_REGISTRO' for h in d['history'])"
PERFIL='"birthDate":"1994-03-01","biologicalSex":"FEMALE","heightCm":165,"currentWeightKg":62,"fitnessLevel":"BEGINNER","goalType":"GENERAL_FITNESS","goalText":"Validacion","trainingLocation":"HOME","daysPerWeek":3,"availableDays":[1,3,5],"equipmentCodes":["body weight","dumbbell"],"sessionMinutes":45'
llamar POST /users/me/profile 201 "{$PERFIL}" "$TOKEN"
llamar POST /users/me/plan/generate 201 "" "$TOKEN"
llamar GET /users/me/plan/current 200 "" "$TOKEN"; cp "$TMP" "$SALIDA/plan_actual.json"
comprobar "plan del motor de reglas, sin modelo de IA" "d['generationSource']=='RULE_ENGINE' and d['modelName'] is None"
comprobar "plan con 3 entrenamientos y ejercicios" "len(d['workouts'])==3 and all(len(w['exercises'])>0 for w in d['workouts'])"
PLAN="$(campo "d['planId']")"
W1="$(campo "d['workouts'][0]['plannedWorkoutId']")"; PE="$(campo "d['workouts'][0]['exercises'][0]['plannedExerciseId']")"
EX1="$(campo "d['workouts'][0]['exercises'][0].get('exerciseId')")"
W2="$(campo "d['workouts'][1]['plannedWorkoutId']")"; W3="$(campo "d['workouts'][2]['plannedWorkoutId']")"
llamar POST "/workouts/$W1/start" 201 "" "$TOKEN"; S="$(campo "d['sessionId']")"
llamar PUT "/sessions/$S/exercises/$PE" 200 '{"actualSets":0,"skipReason":"PAIN_OR_DISCOMFORT"}' "$TOKEN"
llamar POST "/sessions/$S/finish" 200 '{"sessionRpe":6,"satisfaction":4}' "$TOKEN"
llamar POST "/workouts/$W2/skip" 204 '{"reason":"PAIN_OR_DISCOMFORT"}' "$TOKEN"
llamar POST "/workouts/$W3/skip" 204 '{"reason":"LACK_OF_TIME","lackOfTimeContext":"IMPREVISTO"}' "$TOKEN"
llamar GET /users/me/pain-exclusions 200 "" "$TOKEN"; cp "$TMP" "$SALIDA/exclusiones_dolor.json"
llamar GET /users/me/pain-exclusions/effective 200 "" "$TOKEN"; cp "$TMP" "$SALIDA/exclusiones_efectivas.json"
llamar GET /users/me/plan/adaptations 200 "" "$TOKEN"; cp "$TMP" "$SALIDA/adaptaciones.json"
# Persistencia en la base (Neon): otra sesion de login ve el mismo plan y la sesion cerrada.
llamar POST /auth/login 200 "{\"email\":\"$U\",\"password\":\"$CLAVE\"}"; T2="$(campo "d['token']")"
llamar GET /users/me/plan/current 200 "" "$T2"
comprobar "persistencia: mismo plan tras un nuevo login" "str(d['planId'])=='$PLAN'"
llamar GET /admin/operations 403 "" "$T2"

# --- Ampliacion integral (22/12): push, recuperacion, eliminacion ---
FID="fid-sintetico-$T"
llamar PUT /users/me/push-devices 201 "{\"installationId\":\"$FID\",\"platform\":\"ANDROID\",\"appId\":\"pe.fit.kora\",\"appVersion\":\"19-interna\"}" "$T2"
llamar PUT /users/me/push-devices 200 "{\"installationId\":\"$FID\",\"platform\":\"ANDROID\",\"appId\":\"pe.fit.kora\",\"appVersion\":\"19-interna\"}" "$T2"
llamar GET /users/me/push-devices 200 "" "$T2"; cp "$TMP" "$SALIDA/push_devices.json"
llamar GET /users/me/notification-preferences 200 "" "$T2"; cp "$TMP" "$SALIDA/preferencias.json"
llamar POST /auth/password-reset/request 202 "{\"email\":\"$U\"}"; cp "$TMP" "$SALIDA/reset_existente.json"
llamar POST /auth/password-reset/request 202 "{\"email\":\"no-existe-$T@pruebas.invalid\"}"; cp "$TMP" "$SALIDA/reset_inexistente.json"
pasos=$((pasos+1)); if cmp -s "$SALIDA/reset_existente.json" "$SALIDA/reset_inexistente.json"; then echo "ok    recuperacion: misma respuesta exista o no la cuenta"; else fallos=$((fallos+1)); echo "FALLO recuperacion: respuestas distintas"; fi
llamar POST /auth/password-reset/confirm 400 '{"token":"000000","newPassword":"OtraClave12345"}'; cp "$TMP" "$SALIDA/reset_codigo_falso.json"
llamar POST /auth/password-reset/confirm 400 "{\"token\":\"Ab3 dE9\\nxY7\\u00a0Kq2\",\"newPassword\":\"OtraClave12345\"}"; cp "$TMP" "$SALIDA/reset_codigo_con_espacios.json"
# Los cuerpos de error llevan "timestamp": se comparan estado, mensaje y detalles, no los bytes.
mismo_error() { python3 -I -c "import json,sys; f=lambda p: {k: v for k, v in json.load(open(p)).items() if k != 'timestamp'}; sys.exit(0 if f(sys.argv[1]) == f(sys.argv[2]) else 1)" "$1" "$2"; }
pasos=$((pasos+1)); if mismo_error "$SALIDA/reset_codigo_falso.json" "$SALIDA/reset_codigo_con_espacios.json"; then echo "ok    recuperacion: codigo con espacios y saltos -> mismo 400 generico"; else fallos=$((fallos+1)); echo "FALLO recuperacion con espacios: $(cat $SALIDA/reset_codigo_con_espacios.json)"; fi
llamar DELETE "/users/me/push-devices/$FID" 204 "" "$T2"
# Contrato desde cd07435e: contrasena incorrecta -> 403 REAUTENTICACION_FALLIDA y la cuenta no se elimina.
llamar DELETE /users/me 403 '{"password":"ClaveIncorrecta999","confirm":true}' "$T2"; cp "$TMP" "$SALIDA/eliminar_clave_mala.json"
comprobar "eliminacion con contrasena incorrecta: REAUTENTICACION_FALLIDA" "'REAUTENTICACION_FALLIDA' in d['details']"
llamar DELETE /users/me 200 "{\"password\":\"$CLAVE\",\"confirm\":true}" "$T2"; cp "$TMP" "$SALIDA/eliminacion.json"
comprobar "cuenta eliminada (DELETED)" "d['status']=='DELETED'"
llamar POST /auth/login 401 "{\"email\":\"$U\",\"password\":\"$CLAVE\"}"
llamar GET /users/me 401 "" "$T2"
echo "RESULTADO: $pasos comprobaciones, $fallos fallos"
