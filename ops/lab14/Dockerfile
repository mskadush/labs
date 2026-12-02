# Lab 14 web image: the Ktor service from `./gradlew :service:installDist`, on a JDK base so `curl` exists
# for the Swarm health check. Build from the repo root:
#   ./gradlew :service:installDist
#   docker build -f ops/lab14/Dockerfile -t lab14-web:1 .
#   docker build -f ops/lab14/Dockerfile --build-arg HEALTH_FAIL=true -t lab14-web:bad .   # bad-rollout image
FROM eclipse-temurin:21-jdk
ARG HEALTH_FAIL=false
ENV HEALTH_FAIL=${HEALTH_FAIL} \
    JAVA_OPTS="-XX:MaxRAMPercentage=70"
COPY service/build/install/service /app
EXPOSE 8080
ENTRYPOINT ["/app/bin/service"]
