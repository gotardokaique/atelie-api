FROM eclipse-temurin:27-jre-alpine

WORKDIR /app

RUN apk add --no-cache curl

COPY gestao/target/*.jar app.jar

ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]