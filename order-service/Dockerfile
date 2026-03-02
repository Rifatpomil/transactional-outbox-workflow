FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
# The fat jar is produced by spring-boot-maven-plugin repackage
COPY target/order-service-*.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]
