FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN ./mvnw -B -q dependency:go-offline
COPY src src
RUN ./mvnw -B -q -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre
RUN useradd --system portal
WORKDIR /app
COPY --from=build /app/target/*.jar portal.jar
USER portal
# Half of the server's memory for Java's heap. The rest is for Java itself and uploads.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=50", "-XX:+ExitOnOutOfMemoryError", "-jar", "portal.jar"]
