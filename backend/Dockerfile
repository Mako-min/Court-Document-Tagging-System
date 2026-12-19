FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /project
COPY pom.xml settings.xml ./
COPY src src
RUN mvn -s settings.xml -B package

FROM eclipse-temurin:21.0.9_10-jre-alpine
WORKDIR /srv/court
RUN addgroup -S court && adduser -S court -G court && mkdir files && chown court:court files
COPY --from=build /project/target/mingli-1.0.0.jar app.jar
USER court
ENTRYPOINT ["java","-jar","app.jar"]
