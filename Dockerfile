# One Dockerfile for every app; compose picks the module with the APP build argument.
# The build stage is identical for all of them, so Maven runs once.
FROM maven:3.10.3-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY libs libs
COPY apps apps
RUN --mount=type=cache,target=/root/.m2 mvn -B -q package -DskipTests

FROM eclipse-temurin:21-jre
ARG APP
COPY --from=build /src/apps/${APP}/target/${APP}-*.jar /app.jar
USER 1000
ENTRYPOINT ["java", "-jar", "/app.jar"]
