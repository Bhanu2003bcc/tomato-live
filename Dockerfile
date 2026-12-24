FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /build
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
# Separate step, so libraries are downloaded again only when pom.xml changes.
RUN ./mvnw -B -ntp -q dependency:go-offline
COPY src/main/ src/main/
# Tests need Docker, so CI runs them instead of this build.
RUN ./mvnw -B -ntp -q -DskipTests package \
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
USER app
EXPOSE 8080
# Only 40% for objects: classes, compiled code and threads need over 200 MB more, and the smallest server has 512 MB.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=40", "-XX:+ExitOnOutOfMemoryError", "-jar", "app.jar"]
