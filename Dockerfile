# Comes with Maven, so the build does not have to download it.
FROM maven:3.9.16-eclipse-temurin-21-alpine AS build
WORKDIR /build
COPY deploy/maven-settings.xml pom.xml ./
# Separate step, so libraries are downloaded again only when pom.xml changes.
# Maven Central sometimes refuses shared builders such as Render's. Then the rest comes from a slower mirror.
RUN mvn -B -ntp -q dependency:go-offline || mvn -s maven-settings.xml -B -ntp -q dependency:go-offline
COPY src/main/ src/main/
# Tests need Docker, so CI runs them instead of this build.
RUN mvn -s maven-settings.xml -B -ntp -q -DskipTests package \
    && java -Djarmode=tools -jar target/tomato-live-*.jar extract --layers --destination layers \
    && mv layers/application/tomato-live-*.jar layers/application/app.jar

FROM eclipse-temurin:21-jre-alpine
RUN adduser -S -D -H app
WORKDIR /app
# Lets the application check that it is really talking to Supabase.
COPY deploy/supabase-ca.crt ./
COPY --from=build /build/layers/dependencies/ ./
COPY --from=build /build/layers/snapshot-dependencies/ ./
COPY --from=build /build/layers/application/ ./
# A practice start that saves the loaded classes, so that real starts take a third less time. It connects to nothing:
# the settings are placeholders, and it ends just before the server would open.
RUN DATABASE_URL=jdbc:postgresql://none/none DATABASE_USERNAME=none DATABASE_PASSWORD=none \
    REDIS_URL=redis://none:6379 RABBITMQ_URL=amqp://none \
    JWT_SECRET=placeholder-placeholder-placeholder WEBHOOK_SECRET=none EVAL_ENABLED=true \
    java -XX:ArchiveClassesAtExit=app.jsa -Xlog:disable -Dspring.context.exit=onRefresh \
    -Dspring.flyway.enabled=false -Dspring.jpa.hibernate.ddl-auto=none \
    -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false \
    -Dspring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect -jar app.jar
USER app
EXPOSE 8080
# Only 40% for objects: classes, compiled code and threads need over 200 MB more, and the smallest server has 512 MB.
ENTRYPOINT ["java", "-XX:SharedArchiveFile=app.jsa", "-XX:MaxRAMPercentage=40", "-XX:+ExitOnOutOfMemoryError", "-jar", "app.jar"]
