FROM maven:3.9.6-eclipse-temurin-21-alpine AS build
WORKDIR /workspace

COPY pom.xml .
COPY common/pom.xml common/pom.xml
COPY common/src common/src
COPY fraud-detection-service/pom.xml fraud-detection-service/pom.xml
COPY fraud-detection-service/src fraud-detection-service/src

RUN mvn clean package -pl common,fraud-detection-service -am -DskipTests -B

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S payflow && adduser -S payflow -G payflow
USER payflow

COPY --from=build /workspace/fraud-detection-service/target/*.jar app.jar
EXPOSE 8082
ENTRYPOINT ["java", \
  "-Djava.security.egd=file:/dev/./urandom", \
  "-XX:+UseContainerSupport", \
  "-XX:MaxRAMPercentage=75.0", \
  "-jar", "app.jar"]
