# syntax=docker/dockerfile:1
# Agencia do ICEIBank (Sprint 4). Build em dois estagios: o Maven compila o jar e a imagem final
# so leva o JRE + o jar (menor e sem ferramentas de build).

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
# Baixa as dependencias numa camada propria: mudar o codigo nao baixa tudo de novo.
RUN --mount=type=cache,target=/root/.m2 mvn -q -B dependency:go-offline || true
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -q -B package -DskipTests \
    && cp target/iceibank-agencia-*.jar /app.jar

FROM eclipse-temurin:21-jre
# curl so para o healthcheck do compose (GET /saude).
RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /app.jar app.jar
# Estado (estado-agencia-N.json), logs e marcadores de falha: tudo no volume.
ENV DATA_DIR=/dados
VOLUME /dados
CMD ["java", "-jar", "app.jar"]
