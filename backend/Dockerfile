# Etapa 1: compilar el JAR. Esta imagen pesada (JDK + Maven) no llega a producción.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Primero solo el pom: mientras no cambien las dependencias, Docker reutiliza esta capa y no las descarga.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
# Los tests corren en la CI; acá necesitarían Docker dentro de Docker (Testcontainers).
RUN mvn -B -q -DskipTests package && cp target/blvalidator-*.jar app.jar

# Etapa 2: solo el JRE y el JAR.
FROM eclipse-temurin:21-jre
WORKDIR /app
# Usuario sin privilegios: si alguien compromete la aplicación, no es root dentro del contenedor.
RUN groupadd --system app && useradd --system --gid app --no-create-home app
COPY --from=build /build/app.jar /app/app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
