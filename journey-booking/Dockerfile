FROM eclipse-temurin:21.0.8_9-jre-alpine
MAINTAINER jeromevdl
VOLUME /tmp
ARG JAR_FILE
COPY ${JAR_FILE} app.jar
ENTRYPOINT ["java","-Djava.security.egd=file:/dev/./urandom","-jar","/app.jar"]