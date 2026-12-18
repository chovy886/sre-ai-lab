# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-21 AS build
ARG MAVEN_MIRROR_URL=https://maven.aliyun.com/repository/public
WORKDIR /workspace
COPY pom.xml .
RUN mkdir -p /root/.m2 \
    && printf '%s\n' \
       '<settings xmlns="http://maven.apache.org/SETTINGS/1.2.0">' \
       '  <mirrors>' \
       '    <mirror>' \
       '      <id>build-mirror</id>' \
       '      <mirrorOf>*</mirrorOf>' \
       "      <url>${MAVEN_MIRROR_URL}</url>" \
       '    </mirror>' \
       '  </mirrors>' \
       '</settings>' > /root/.m2/settings.xml
COPY src ./src
RUN mvn -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
RUN useradd --system --uid 10001 --create-home shop
COPY --from=build /workspace/target/shop-backend-0.1.0-SNAPSHOT.jar /app/app.jar
USER shop
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=70.0"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
