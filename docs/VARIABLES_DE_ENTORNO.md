# Variables de entorno

Toda la configuración llega por variables de entorno; el repositorio no contiene ningún secreto. Esta lista sale de `application.properties` y `application-prod.properties`. Aquí no se asigna ningún valor de producción.

## Obligatorias para arrancar con `prod`

| Variable | Valor | Notas |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod` | Activa el perfil de publicación: base de datos sin valores por omisión, HTTPS obligatorio, errores sin detalles internos y guardas de seguridad |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://<host>/<base>?sslmode=require` | **Secreto operativo.** Con `prod` no tiene valor por omisión: si falta, la aplicación no arranca |
| `SPRING_DATASOURCE_USERNAME` | `<usuario>` | Ídem |
| `DB_PASSWORD` | `<SECRETO>` | Solo como variable del servicio |
| `JWT_SECRET` | `<SECRETO>` | Al menos 32 bytes (por ejemplo, `openssl rand -base64 48`); si es más corto, no arranca. Un secreto propio por entorno |
| Puerto | `SERVER_PORT` | Spring escucha en el 8080 si no se indica otro. En Railway: `SERVER_PORT` con el puerto que asigne la plataforma, o el servicio apuntando al 8080 |

**Riesgo:** sin `prod`, `SPRING_DATASOURCE_URL` y `SPRING_DATASOURCE_USERNAME` tienen como valor por omisión la base Neon actual. Arranca siempre con `SPRING_PROFILES_ACTIVE=prod` y con la URL explícita.

## Según la función que se active

| Función | Variables | Notas |
|---|---|---|
| Zona horaria | `TZ=UTC` | Recomendada |
| Migraciones | `FITSENSE_FLYWAY_MIGRATE` | Por omisión `false`: con migraciones pendientes la aplicación **no arranca** y la base no cambia (`ProteccionDeMigraciones`). Ponerla a `true` solo en el despliegue que deba migrar, tras una copia verificada, y quitarla después |
| CORS | `FITSENSE_CORS_ORIGINS` | Orígenes exactos separados por comas; no admite comodines. Para la página web de eliminación: los orígenes de la Landing |
| Proxy y HTTPS | `FITSENSE_FORWARD_HEADERS_STRATEGY` (`native`), `SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES` | La segunda solo si el proxy de la plataforma no está en los rangos de confianza de Tomcat, y nunca `.*` |
| IA (Replicate) | `FITSENSE_AI_ENABLED` (por omisión `true`), `REPLICATE_API_TOKEN` (**SECRETO**) | Sin token, la IA no puede generar. En entornos de prueba: `FITSENSE_AI_ENABLED=false`, sin coste. Modelo, tiempos y presupuestos tienen los valores aprobados: no definirlos |
| Correo | `FITSENSE_MAIL_TRANSPORT` (`none` / `smtp` / `resend`), `FITSENSE_MAIL_FROM`, `FITSENSE_MAIL_FROM_NAME`, `FITSENSE_MAIL_REPLY_TO`, `FITSENSE_MAIL_API_KEY` (**SECRETO**), `FITSENSE_MAIL_LOGO_URL` | Con `resend` es obligatoria la clave; `from` y `reply-to` se validan al arrancar |
| Recuperación de contraseña | `FITSENSE_PASSWORD_RESET_DELIVERY=email`, `FITSENSE_PASSWORD_RESET_LINK_TEMPLATE` | La plantilla debe ser https y contener el marcador del token. `dev-log` solo se admite con `local-dev` |
| Eliminación web | `FITSENSE_ACCOUNT_DELETION_WEB_LINK_TEMPLATE` (`https://…/eliminar-cuenta.html#token={token}`), `FITSENSE_ACCOUNT_DELETION_WEB_TTL_MINUTES` (5–120; por omisión 30) | Necesita correo configurado y CORS con el origen de la página |
| Push (Firebase) | `FITSENSE_PUSH_ENABLED`, `FITSENSE_FIREBASE_CREDENTIALS_BASE64` (**SECRETO**), o `FITSENSE_FIREBASE_CREDENTIALS_FILE` / `GOOGLE_APPLICATION_CREDENTIALS`, `FITSENSE_FIREBASE_PROJECT_ID`, `FITSENSE_PUSH_ANDROID_PACKAGE` | Apagado por omisión |
| Consentimientos | `FITSENSE_CONSENT_TERMS_VERSION`, `FITSENSE_CONSENT_PRIVACY_VERSION`, `FITSENSE_CONSENT_ENFORCE_ON_SIGNUP` (por omisión `false`), `FITSENSE_STUDY_CONSENT_VERSION`, `FITSENSE_CONSENT_PRIVACY_RECORD`, y los documentos publicados `fitsense.legal-documents.items[n].*` | La exigencia queda apagada hasta tener los documentos aprobados y Mobile coordinado |

## No definir

Estas variables se quedan con el valor aprobado. Con `prod`, otro valor **impide arrancar** salvo que se declare a propósito en `fitsense.security.guard-overrides` (`GuardasDeSeguridadEnProduccion`):

`FITSENSE_DOSE_ENFORCEMENT`, `FITSENSE_CAPABILITY_ENFORCEMENT`, `FITSENSE_COVERAGE_ENFORCEMENT`, `FITSENSE_DIFFICULTY_GUARD`, `FITSENSE_PAIN_LOCALIZED_REMOVAL`, `FITSENSE_REQUIRE_HTTPS`, `FITSENSE_LOGGING_SENSITIVE_DETAIL`, `FITSENSE_API_DOCS_ENABLED`, `FITSENSE_MANUAL_CYCLE_ENABLED`, `FITSENSE_STUDY_PLANS_REQUIRE_PARTICIPATION`.

Tampoco se define `FITSENSE_RESEARCH_WITHDRAWAL_WEEK`: vale `FLAG`, y pasarla a `EXCLUDE` es la decisión metodológica D-B2, pendiente de aprobación.

## Salud

`GET /actuator/health` es público y no exige HTTPS: la plataforma lo consulta dentro de su red. No expone detalles ni componentes.

## Apéndice: todas las variables
| Variable | Propiedad | Por omisión | Con `prod` |
|---|---|---|---|
| `DB_PASSWORD` | `spring.datasource.password` | (sin valor; obligatoria) | (sin valor; obligatoria) |
| `FITSENSE_ACCOUNT_DELETION_WEB_LINK_TEMPLATE` | `fitsense.account-deletion.web.link-template` | (vacío) | igual |
| `FITSENSE_ACCOUNT_DELETION_WEB_TTL_MINUTES` | `fitsense.account-deletion.web.ttl-minutes` | 30 | igual |
| `FITSENSE_ADAPTATION_CAPABILITY_VALIDATION` | `fitsense.adaptation.capability-validation.enabled` | false | igual |
| `FITSENSE_AI_ADAPTATION_PROMPT_VERSION` | `fitsense.ai.adaptation.prompt-version` | v2.1 | igual |
| `FITSENSE_AI_API_FORMAT` | `fitsense.ai.api-format` | (vacío) | igual |
| `FITSENSE_AI_BASE_URL` | `fitsense.ai.base-url` | https://api.replicate.com/v1/models/openai/gpt-5-mini/predictions | igual |
| `FITSENSE_AI_CONNECT_TIMEOUT_SECONDS` | `fitsense.ai.connect-timeout-seconds` | 10 | igual |
| `FITSENSE_AI_COST_INPUT_USD_PER_MILLION` | `fitsense.ai.cost.input-usd-per-million` | 0.25 | igual |
| `FITSENSE_AI_COST_OUTPUT_USD_PER_MILLION` | `fitsense.ai.cost.output-usd-per-million` | 2.00 | igual |
| `FITSENSE_AI_ENABLED` | `fitsense.ai.enabled` | true | igual |
| `FITSENSE_AI_GENERATE_FEASIBILITY_PRECHECK` | `fitsense.ai.generate.feasibility-precheck` | true | igual |
| `FITSENSE_AI_GENERATE_MAX_PER_HOUR` | `fitsense.ai.generate.max-per-hour` | 5 | igual |
| `FITSENSE_AI_GENERATE_MIN_ATTEMPT_SECONDS` | `fitsense.ai.generate.min-attempt-seconds` | 40 | igual |
| `FITSENSE_AI_GENERATE_TOTAL_BUDGET_SECONDS` | `fitsense.ai.generate.total-budget-seconds` | 0 | igual |
| `FITSENSE_AI_MAX_COMPLETION_TOKENS` | `fitsense.ai.max-completion-tokens` | 16000 | igual |
| `FITSENSE_AI_MODEL` | `fitsense.ai.model` | gpt-5-mini | igual |
| `FITSENSE_AI_OPERATIONS_RECOVERY_ENABLED` | `fitsense.ai-operations.recovery.enabled` | true | igual |
| `FITSENSE_AI_OPERATIONS_RECOVERY_INITIAL_DELAY_MS` | `fitsense.ai-operations.recovery.initial-delay-ms` | 60000 | igual |
| `FITSENSE_AI_OPERATIONS_RECOVERY_INTERVAL_MS` | `fitsense.ai-operations.recovery.interval-ms` | 120000 | igual |
| `FITSENSE_AI_OPERATIONS_SYNC_ORPHAN_SECONDS` | `fitsense.ai-operations.sync-orphan-seconds` | 1800 | igual |
| `FITSENSE_AI_OPERATIONS_WEEKLY_RECOVERY_HOURS` | `fitsense.ai-operations.weekly-recovery-hours` | 24 | igual |
| `FITSENSE_AI_POLL_INTERVAL_MILLIS` | `fitsense.ai.poll-interval-millis` | 1000 | igual |
| `FITSENSE_AI_POLL_READ_TIMEOUT_SECONDS` | `fitsense.ai.poll-read-timeout-seconds` | 30 | igual |
| `FITSENSE_AI_PREFER_WAIT_SECONDS` | `fitsense.ai.prefer-wait-seconds` | 60 | igual |
| `FITSENSE_AI_READ_TIMEOUT_SECONDS` | `fitsense.ai.read-timeout-seconds` | 90 | igual |
| `FITSENSE_AI_REASONING_EFFORT` | `fitsense.ai.reasoning-effort` | medium | igual |
| `FITSENSE_AI_VERBOSITY` | `fitsense.ai.verbosity` | low | igual |
| `FITSENSE_API_DOCS_ENABLED` | `fitsense.api-docs.enabled` | false | igual |
| `FITSENSE_APPROVALS_FILTER_ENABLED` | `fitsense.approvals.filter-enabled` | false | igual |
| `FITSENSE_AUTH_LOGIN_FAILURES_PER_ACCOUNT` | `fitsense.auth-rate-limit.login-failures-per-account` | 5 | igual |
| `FITSENSE_AUTH_LOGIN_PER_IP` | `fitsense.auth-rate-limit.login-per-ip` | 60 | igual |
| `FITSENSE_AUTH_RATE_LIMIT_WINDOW_MINUTES` | `fitsense.auth-rate-limit.window-minutes` | 15 | igual |
| `FITSENSE_AUTH_REGISTER_PER_IP` | `fitsense.auth-rate-limit.register-per-ip` | 30 | igual |
| `FITSENSE_CAPABILITY_ENFORCEMENT` | `fitsense.capability.enforcement` | ENFORCE | igual |
| `FITSENSE_CONSENT_ACCEPT_PER_IP` | `fitsense.consent.accept-per-ip` | 20 | igual |
| `FITSENSE_CONSENT_ENFORCE_ON_SIGNUP` | `fitsense.consent.enforce-on-signup` | false | igual |
| `FITSENSE_CONSENT_PRIVACY_RECORD` | `fitsense.consent.privacy-record` | ACEPTACION | igual |
| `FITSENSE_CONSENT_PRIVACY_VERSION` | `fitsense.consent.privacy-version` | (vacío) | igual |
| `FITSENSE_CONSENT_TERMS_VERSION` | `fitsense.consent.terms-version` | (vacío) | igual |
| `FITSENSE_CORS_ORIGINS` | `fitsense.cors.allowed-origins` | (vacío) | igual |
| `FITSENSE_COVERAGE_ENFORCEMENT` | `fitsense.coverage.enforcement` | ENFORCE_AI_ONLY | igual |
| `FITSENSE_COVERAGE_PREGENERATION` | `fitsense.coverage.pregeneration` | OBSERVE | igual |
| `FITSENSE_DIFFICULTY_GUARD` | `fitsense.adaptation.difficulty-guard` | preferencia | igual |
| `FITSENSE_DOSE_ENFORCEMENT` | `fitsense.dose.enforcement` | ENFORCE | igual |
| `FITSENSE_FIREBASE_CREDENTIALS_BASE64` | `fitsense.push.credentials-base64` | (vacío) | igual |
| `FITSENSE_FIREBASE_CREDENTIALS_FILE` | `fitsense.push.credentials-file` | (vacío) | igual |
| `FITSENSE_FIREBASE_PROJECT_ID` | `fitsense.push.firebase.project-id` | kora-fitpe | igual |
| `FITSENSE_FLYWAY_MIGRATE` | `fitsense.flyway.migrate` | false | false |
| `FITSENSE_FORWARD_HEADERS_STRATEGY` | `server.forward-headers-strategy` | native | igual |
| `FITSENSE_LOGGING_SENSITIVE_DETAIL` | `fitsense.logging.sensitive-detail` | false | igual |
| `FITSENSE_MAIL_API_BASE_URL` | `fitsense.mail.api-base-url` | (vacío) | igual |
| `FITSENSE_MAIL_API_KEY` | `fitsense.mail.api-key` | (vacío) | igual |
| `FITSENSE_MAIL_FROM` | `fitsense.mail.from` | (vacío) | igual |
| `FITSENSE_MAIL_FROM_NAME` | `fitsense.mail.from-name` | Kora | igual |
| `FITSENSE_MAIL_LOGO_URL` | `fitsense.mail.logo-url` | https://koralabs.fit/assets/apple-touch-icon.png | igual |
| `FITSENSE_MAIL_REPLY_TO` | `fitsense.mail.reply-to` | (vacío) | igual |
| `FITSENSE_MAIL_TRANSPORT` | `fitsense.mail.transport` | none | igual |
| `FITSENSE_MANUAL_CYCLE_ENABLED` | `fitsense.cycle.manual-run.enabled` | false | igual |
| `FITSENSE_P03_POR_COLOCACION` | `fitsense.regeneracion.p03-por-colocacion` | false | igual |
| `FITSENSE_PAIN_LOCALIZED_REMOVAL` | `fitsense.adaptation.pain-localized-removal` | on | igual |
| `FITSENSE_PASSWORD_RESET_DELIVERY` | `fitsense.password-reset.delivery` | none | igual |
| `FITSENSE_PASSWORD_RESET_LINK_TEMPLATE` | `fitsense.password-reset.link-template` | (vacío) | igual |
| `FITSENSE_PASSWORD_RESET_MAX_PER_HOUR` | `fitsense.password-reset.max-requests-per-hour` | 3 | igual |
| `FITSENSE_PASSWORD_RESET_TTL_MINUTES` | `fitsense.password-reset.ttl-minutes` | 30 | igual |
| `FITSENSE_PLANNING_POLICY` | `fitsense.planning.policy` | PLAN-REV-2.0 | igual |
| `FITSENSE_PLANNING_POLICY_ALLOW_CANDIDATES` | `fitsense.planning.policy.allow-candidates` | true | igual |
| `FITSENSE_PLAN_GENERATION_HEARTBEAT_MS` | `fitsense.plan-generation.heartbeat-ms` | 20000 | igual |
| `FITSENSE_PLAN_GENERATION_LEASE_SECONDS` | `fitsense.plan-generation.lease-seconds` | 90 | igual |
| `FITSENSE_PLAN_GENERATION_MAX_EXECUTIONS` | `fitsense.plan-generation.max-executions` | 3 | igual |
| `FITSENSE_PLAN_GENERATION_MAX_PROCESSING_SECONDS` | `fitsense.plan-generation.max-processing-seconds` | 1800 | igual |
| `FITSENSE_PLAN_GENERATION_MAX_QUEUED_SECONDS` | `fitsense.plan-generation.max-queued-seconds` | 1800 | igual |
| `FITSENSE_PLAN_GENERATION_RECOVER_MS` | `fitsense.plan-generation.recover-ms` | 30000 | igual |
| `FITSENSE_PROGRESSION_ENABLED` | `fitsense.adaptation.progression.enabled` | true | igual |
| `FITSENSE_PUBLIC_RATE_LIMIT` | `fitsense.public-rate-limit.max-per-window` | 20 | igual |
| `FITSENSE_PUSH_ANDROID_PACKAGE` | `fitsense.push.android.package` | pe.fit.kora | igual |
| `FITSENSE_PUSH_DETECTION_WINDOW_HOURS` | `fitsense.push.detection-window-hours` | 6 | igual |
| `FITSENSE_PUSH_ENABLED` | `fitsense.push.enabled` | false | igual |
| `FITSENSE_PUSH_MAX_ATTEMPTS` | `fitsense.push.max-attempts` | 5 | igual |
| `FITSENSE_PUSH_MAX_DEVICES_PER_USER` | `fitsense.push.max-devices-per-user` | 5 | igual |
| `FITSENSE_PUSH_TTL_HOURS` | `fitsense.push.ttl-hours` | 24 | igual |
| `FITSENSE_REQUIRE_HTTPS` | `fitsense.security.require-https` | false | true |
| `FITSENSE_RESEARCH_WITHDRAWAL_WEEK` | `fitsense.research.withdrawal-week` | FLAG | igual |
| `FITSENSE_STUDY_CONSENT_VERSION` | `fitsense.study.consent-version` | MVP-1.0 | igual |
| `FITSENSE_STUDY_PLANS_REQUIRE_PARTICIPATION` | `fitsense.study.plans-require-participation` | true | igual |
| `FITSENSE_V8C_PATTERN_RULE` | `fitsense.adaptation.v8c.pattern-rule` | multiconjunto | igual |
| `FITSENSE_WEEKLY_CYCLE_CATCH_UP_HOURS` | `fitsense.weekly-cycle.catch-up-hours` | 24 | igual |
| `FITSENSE_WEEKLY_CYCLE_CATCH_UP_MAX_ATTEMPTS` | `fitsense.weekly-cycle.catch-up-max-attempts` | 3 | igual |
| `JWT_SECRET` | `authorization.jwt.secret` | (sin valor; obligatoria) | igual |
| `REPLICATE_API_TOKEN` | `fitsense.ai.api-token` | (vacío) | igual |
| `SPRING_DATASOURCE_URL` | `spring.datasource.url` | URL de la base Neon actual (ver «Riesgo» arriba)| (sin valor; obligatoria) |
| `SPRING_DATASOURCE_USERNAME` | `spring.datasource.username` | neondb_owner | (sin valor; obligatoria) |

Total: 92 variables.
