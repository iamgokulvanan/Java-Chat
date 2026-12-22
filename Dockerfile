FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests compile dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/dependency

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/classes ./target/classes
COPY --from=build /app/target/dependency ./target/dependency
RUN mkdir -p /app/data /app/logs
ENV ENABLE_TCP=false
EXPOSE 8080
CMD ["sh", "-c", "exec java -cp target/classes:target/dependency/* com.gokul.chat.server.ChatServer"]
