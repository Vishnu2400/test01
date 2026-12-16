#!/usr/bin/env python3
"""Writes pom.xml and Dockerfile for a service module. Usage: gen_module.py <module> <port> <feature,...>

Features: web, jpa, kafka, redis, resilience, gateway, testcontainers
"""
import sys, pathlib

DEPS = {
    "web": [("org.springframework.boot", "spring-boot-starter-web", None),
            ("org.springframework.boot", "spring-boot-starter-validation", None),
            ("org.springdoc", "springdoc-openapi-starter-webmvc-ui", None)],
    "jpa": [("org.springframework.boot", "spring-boot-starter-data-jpa", None),
            ("org.flywaydb", "flyway-core", None),
            ("org.flywaydb", "flyway-database-postgresql", None),
            ("org.postgresql", "postgresql", "runtime")],
    "kafka": [("org.springframework.kafka", "spring-kafka", None)],
    "redis": [("org.springframework.boot", "spring-boot-starter-data-redis", None)],
    "resilience": [("io.github.resilience4j", "resilience4j-spring-boot3", None),
                   ("org.springframework.boot", "spring-boot-starter-aop", None)],
    "gateway": [("org.springframework.cloud", "spring-cloud-starter-gateway-server-webflux", None),
                ("org.springframework.boot", "spring-boot-starter-data-redis-reactive", None),
                ("org.springdoc", "springdoc-openapi-starter-webflux-ui", None)],
    "testcontainers": [("org.springframework.boot", "spring-boot-testcontainers", "test"),
                       ("org.testcontainers", "junit-jupiter", "test"),
                       ("org.testcontainers", "postgresql", "test")],
    "testcontainers-kafka": [("org.testcontainers", "kafka", "test"),
                             ("org.springframework.kafka", "spring-kafka-test", "test")],
}
BASE = [("com.payments", "common-lib", None),
        ("org.springframework.boot", "spring-boot-starter-actuator", None),
        ("io.micrometer", "micrometer-registry-prometheus", "runtime"),
        ("org.projectlombok", "lombok", "provided"),
        ("org.springframework.boot", "spring-boot-starter-test", "test")]

def dep(g, a, scope):
    s = f"\n            <scope>{scope}</scope>" if scope else ""
    return f"""        <dependency>
            <groupId>{g}</groupId>
            <artifactId>{a}</artifactId>{s}
        </dependency>"""

def main():
    module, port, features = sys.argv[1], sys.argv[2], [f for f in sys.argv[3].split(",") if f]
    deps = BASE + [d for f in features for d in DEPS[f]]
    root = pathlib.Path(__file__).resolve().parent.parent / module
    root.mkdir(exist_ok=True)
    failsafe = """
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-failsafe-plugin</artifactId>
            </plugin>""" if "testcontainers" in features else ""
    (root / "pom.xml").write_text(f"""<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>com.payments</groupId>
        <artifactId>payments-platform</artifactId>
        <version>1.0.0-SNAPSHOT</version>
    </parent>
    <artifactId>{module}</artifactId>
    <name>{module}</name>

    <dependencies>
{chr(10).join(dep(*d) for d in deps)}
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>{failsafe}
        </plugins>
    </build>
</project>
""")
    (root / "Dockerfile").write_text(f"""# Build the jar first on the host: mvn -DskipTests package (or: make up)
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY target/otel/opentelemetry-javaagent.jar /otel/opentelemetry-javaagent.jar
COPY target/app.jar /app/app.jar
ENV JAVA_TOOL_OPTIONS="-javaagent:/otel/opentelemetry-javaagent.jar -XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError"
EXPOSE {port}
HEALTHCHECK --interval=10s --timeout=5s --start-period=60s --retries=10 \\
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/{port} && printf "GET /actuator/health/readiness HTTP/1.0\\r\\n\\r\\n" >&3 && grep -q UP <&3'
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
""")

main()
