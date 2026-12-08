# ---------- Etapa 1: compilar con el JDK 17 ----------
FROM eclipse-temurin:17-jdk AS build
WORKDIR /workspace

# Primero solo lo necesario para bajar dependencias: esta capa se reutiliza mientras el pom no cambie
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN ./mvnw -B -q dependency:go-offline

COPY src src
RUN ./mvnw -B -q -DskipTests package \
    && java -Djarmode=tools -jar target/payments-api-0.0.1-SNAPSHOT.jar extract --layers --launcher --destination extracted

# ---------- Etapa 2: correr solo con el JRE 17 ----------
FROM eclipse-temurin:17-jre
WORKDIR /app

# Usuario sin privilegios: si alguien compromete la app, no es root dentro del contenedor
RUN groupadd --system app && useradd --system --gid app app

# Capas de Spring Boot, de la que menos cambia a la que más: dependencias primero, código al final
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

USER app
EXPOSE 8080

# Usar hasta el 75% de la memoria asignada al contenedor
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
