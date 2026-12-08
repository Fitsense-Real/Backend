# Imagen del Backend de Kora (Spring Boot, Java 21). La usa el entorno develop en Render (render.yaml).
# Solo empaqueta el jar: toda la configuracion llega por variables de entorno del servicio.
# El puerto lo fija SERVER_PORT (Spring lo lee del entorno); si no se define, 8080.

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
