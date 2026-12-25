FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY . .
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    mvn -B -ntp package
ARG MODULE
RUN cp "$MODULE"/target/*.jar /application.jar

FROM eclipse-temurin:21-jre AS runtime
WORKDIR /app
RUN mkdir data && chown 10001:10001 data
COPY --from=build /application.jar /app/application.jar
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/application.jar"]

FROM maven:3.9-eclipse-temurin-21 AS telemetry
RUN mvn -B -ntp org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy \
    -Dartifact=io.opentelemetry.javaagent:opentelemetry-javaagent:2.15.0 \
    -DoutputDirectory=/agent

FROM runtime AS observed
COPY --from=telemetry /agent/opentelemetry-javaagent-2.15.0.jar /app/agent.jar
ENV JAVA_TOOL_OPTIONS="-javaagent:/app/agent.jar"

FROM runtime AS standard
