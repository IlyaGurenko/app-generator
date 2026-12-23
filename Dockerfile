FROM gradle:8.10-jdk21 AS builder

WORKDIR /home/gradle/src

COPY build.gradle settings.gradle ./
COPY gradle ./gradle

COPY src ./src
RUN gradle shadowJar --no-daemon -x test


FROM eclipse-temurin:21-jre-alpine

WORKDIR /app

COPY --from=builder /home/gradle/src/build/libs/app-generator-1.0-all.jar /app/app.jar

RUN mkdir -p /app/config /app/logs /app/generated

EXPOSE 8080

CMD ["java", "-jar", "/app/app.jar"]