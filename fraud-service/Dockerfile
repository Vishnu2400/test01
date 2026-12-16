# Build the jar first on the host: mvn -DskipTests package (or: make up)
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY target/otel/opentelemetry-javaagent.jar /otel/opentelemetry-javaagent.jar
COPY target/app.jar /app/app.jar
ENV JAVA_TOOL_OPTIONS="-javaagent:/otel/opentelemetry-javaagent.jar -XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8084
HEALTHCHECK --interval=10s --timeout=5s --start-period=60s --retries=10 \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/8084 && printf "GET /actuator/health/readiness HTTP/1.0\r\n\r\n" >&3 && grep -q UP <&3'
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
