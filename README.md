# Kora Backend

API de Kora (FitSense): genera y adapta planes de entrenamiento semanales con IA y con un motor de reglas, registra las sesiones, calcula la adherencia y da soporte al estudio, con analítica, exportaciones, consentimientos y retirada. También gestiona las cuentas: registro, recuperación de contraseña y eliminación desde la app o desde la web, y las notificaciones push.

- Java 21 y Spring Boot 4.1.
- PostgreSQL 16 con migraciones Flyway (V1 a V66).
- Replicate (`gpt-5-mini`) para la IA, Resend o SMTP para el correo y Firebase Cloud Messaging para las notificaciones push.

## Requisitos

- JDK 21.
- Docker, para las pruebas de integración (Testcontainers con `postgres:16-alpine`) y para la base local.
- Maven no hace falta instalarlo: el wrapper `./mvnw` descarga la versión fijada (3.9.16).

## Compilar y probar

```bash
./mvnw -B verify -Pintegration
```

Ejecuta las pruebas unitarias y las de integración sobre un PostgreSQL efímero. No usa Neon, Replicate ni correo real: las pruebas que los necesitan son opt-in y se omiten sin sus propiedades. La CI (`.github/workflows/ci.yml`) ejecuta lo mismo en cada PR y en cada push a `main`, `generation` y `develop`.

```bash
./mvnw -B -DskipTests package   # target/fitsense-backend-0.0.1-SNAPSHOT.jar
```

## Ejecutar en local

```bash
docker compose -f docker-compose.local.yml up -d
SPRING_PROFILES_ACTIVE=local-dev ./mvnw spring-boot:run
./scripts/smoke-local.sh        # prueba de humo contra http://localhost:8080/api/v1
```

El perfil `local-dev` usa la base local, migra al arrancar, apaga la IA y escribe en el log los enlaces de recuperación. `LocalProfileGuard` impide arrancarlo contra una base remota.

## Perfiles

| Perfil | Uso |
|---|---|
| `prod` | Publicación. Base de datos sin valores por omisión, HTTPS obligatorio, sin documentación pública de la API y errores sin detalles internos. Arranque bloqueado si una guarda de seguridad no tiene su valor aprobado |
| `local-dev` | Desarrollo en tu máquina |
| `integration` | Solo pruebas (perfil de Maven `-Pintegration`). `BaseDeProduccionBloqueada` impide conectar con la base de producción |

## Configuración

Todo llega por variables de entorno: [docs/VARIABLES_DE_ENTORNO.md](docs/VARIABLES_DE_ENTORNO.md) lista las obligatorias, las que dependen de cada función y las que no deben definirse. El repositorio no contiene ningún secreto, y `.gitignore` excluye `.env`, claves y credenciales de Firebase.

Salud: `GET /actuator/health`. Es pública, no exige HTTPS y no expone detalles.

## Migraciones

- Las migraciones están en `src/main/resources/db/migration` y van de V1 a V66; no existe la V45.
- Nunca se modifica una migración ya publicada: cualquier cambio de esquema va en una migración nueva.
- Con `prod`, el arranque **no migra** (`ProteccionDeMigraciones`): si hay migraciones pendientes, la aplicación no arranca y la base no cambia.
- Para migrar:
  1. haz una copia verificada de la base;
  2. despliega una vez con `FITSENSE_FLYWAY_MIGRATE=true`;
  3. quita la variable.

  El procedimiento completo está en [docs/FitSense/integracion_final_estudio/05_PREPRODUCCION_Y_MIGRACIONES.md](docs/FitSense/integracion_final_estudio/05_PREPRODUCCION_Y_MIGRACIONES.md) y en [docs/FitSense/cierre_preproduccion/06_OPERACION_RAILWAY_Y_RESPALDOS.md](docs/FitSense/cierre_preproduccion/06_OPERACION_RAILWAY_Y_RESPALDOS.md).

## Documentación

| Tema | Dónde |
|---|---|
| Estado del estudio: elegibilidad, consentimientos, recuperación por correo, cierre semanal, migraciones, trazabilidad, pruebas, contrato con Mobile, retirada, privacidad, eliminación web y decisiones pendientes | `docs/FitSense/integracion_final_estudio/` |
| Operación: seguridad y logs, consentimientos, cierre semanal, correo, Railway y copias, monitorización; plantilla de variables de preproducción | `docs/FitSense/cierre_preproduccion/` |
| Notificaciones push: arranque de Firebase, configuración, contrato con Mobile y eventos | `docs/FitSense/notificaciones_push/` |
| Generación inicial asíncrona | `docs/generacion-inicial-asincrona.md` |
| Adherencia (definición operacional) y seguridad y roles | `docs/FitSense/ADHERENCIA.md`, `docs/FitSense/SEGURIDAD_Y_ROLES.md` |
| Regla O20: equivalencias tras dolor y su herramienta de generación | `docs/FitSense/seguridad_o20/` |
| Consultas SQL de solo lectura y cambio de rol | `docs/FitSense/consultas/`, `docs/FitSense/operaciones/` |
| Verificación de copias de seguridad | `scripts/respaldo/verificar_respaldo.sh` |

El resto de archivos bajo `docs/FitSense/` son **datos de referencia que leen las pruebas**: referencias de generación, correcciones del catálogo y consultas. No hay que moverlos ni editarlos.

Los informes de auditoría, las campañas, las evaluaciones y las evidencias del desarrollo **no están en esta rama**: siguen completos en el historial de `generation`. Algunos comentarios del código citan esos documentos como fundamento de una regla. Para consultarlos:

```bash
git show generation:<ruta>
```
