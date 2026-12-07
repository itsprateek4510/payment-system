FROM eclipse-temurin:25-jre
WORKDIR /app
COPY target/payment-0.0.1-SNAPSHOT.jar app.jar
EXPOSE 8080
ENV JAVA_OPTS=""
VOLUME ["/app/data"]
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
