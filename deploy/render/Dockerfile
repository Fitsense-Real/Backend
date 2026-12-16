# Imagen del Backend de Kora (Spring Boot, Java 21). SOLO para el entorno develop en Render (render.yaml,
# dockerfilePath). Se construye desde la raiz del repositorio:  docker build -f deploy/render/Dockerfile .
# Solo empaqueta el jar: toda la configuracion llega por variables de entorno del servicio.
# El puerto lo fija SERVER_PORT (Spring lo lee del entorno; Render: 10000); si no se define, 8080.
#
# NO mover a la raiz ni llamarlo "Dockerfile" alli: Railway (produccion, rama main) usa automaticamente un
# Dockerfile de la raiz y dejaria de construir con su builder nativo, que arranca con -Dserver.port=$PORT.
# Las exclusiones del contexto estan en Dockerfile.dockerignore (junto a este archivo), no en la raiz, para no
# cambiar lo que Railway incluye en su build.

FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -ntp dependency:go-offline
COPY src/ src/
RUN ./mvnw -B -ntp -DskipTests package && cp target/fitsense-backend-*.jar /app/app.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --no-create-home kora
WORKDIR /app
COPY --from=build /app/app.jar /app/app.jar
USER 10001
# Memoria relativa al limite del contenedor (instancias pequenas, p. ej. 512 MB) y arranque mas rapido con poca CPU.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xss512k"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
