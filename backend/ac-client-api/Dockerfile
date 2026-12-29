FROM docker.1ms.run/library/eclipse-temurin:17-jre-alpine
RUN addgroup -S ac && adduser -S -G ac ac
WORKDIR /app
COPY target/*.jar /app/app.jar
ENV JAVA_OPTS="-XX:MaxRAMPercentage=60 -Duser.timezone=UTC"
EXPOSE 8081
USER ac
ENTRYPOINT ["sh","-c","java $JAVA_OPTS -jar /app/app.jar"]
