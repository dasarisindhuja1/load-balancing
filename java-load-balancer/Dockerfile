FROM maven:3.8.7-eclipse-temurin-17 as builder
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=builder /build/target/java-load-balancer-1.0.0.jar /app/loadbalancer.jar
COPY src/main/resources/lb-config.properties /app/lb-config.properties
EXPOSE 8080
ENV PORT=8080
ENTRYPOINT ["java","-jar","/app/loadbalancer.jar"]
