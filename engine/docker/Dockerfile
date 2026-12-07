FROM eclipse-temurin:21-jre-alpine

WORKDIR /app

# Copy the fat jar
COPY executor/build/libs/pulse-engine-executor-*-all.jar app.jar
COPY eventbus/build/libs/pulse-engine-eventbus-*-all.jar eventbus.jar

EXPOSE 8080 8081

# Run executor by default (eventbus can be set via CMD override)
CMD ["java", "-jar", "app.jar"]
