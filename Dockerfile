# syntax=docker/dockerfile:1

FROM eclipse-temurin:25-jdk AS build
WORKDIR /src

# Gradle and the dependencies are kept in the cache mount below, so changing the code does not download them again.
COPY gradlew gradle.properties settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
COPY src/main src/main

# gradle.properties asks for 3 GB, which is more than small servers have.
RUN --mount=type=cache,target=/root/.gradle \
  ./gradlew shadowJar --no-daemon --console=plain -Dorg.gradle.jvmargs=-Xmx1g

FROM eclipse-temurin:25-jre AS release
WORKDIR /app

# A new volume takes over the owner of this directory, so the bot can write to it without root.
RUN useradd --system --uid 10001 --no-create-home bot \
  && mkdir data \
  && chown bot:bot data

COPY --from=build /src/build/libs/farbverlauf.jar .

USER bot
VOLUME /app/data

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/farbverlauf.jar"]
