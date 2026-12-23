FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.gradle sh gradlew :server:installDist --no-daemon

FROM eclipse-temurin:25-jre
RUN apt-get update && apt-get install -y --no-install-recommends curl openssl sqlite3 \
    && rm -rf /var/lib/apt/lists/* \
    && mkdir /state && chown 10001:10001 /state
COPY --from=build /src/server/build/install/server /opt/server
COPY docker/*.sh /opt/
USER 10001:10001
ENTRYPOINT ["sh", "/opt/start.sh"]
