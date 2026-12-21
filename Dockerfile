# ---------- Stage 1: build the .jar ----------
# A Maven image with Java 21 compiles the code. Nothing from this stage ends up in the final
# image except the finished jar, which keeps the final image small.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
# Download dependencies first, so Docker can reuse them when only the code changes.
RUN mvn -B -q dependency:go-offline
COPY src ./src
# Tests run on your computer with ./mvnw test; skipping them here makes deploys faster.
RUN mvn -B -q -DskipTests package

# ---------- Stage 2: run it ----------
FROM eclipse-temurin:21-jre
# Apache POI measures text to size Excel columns, which needs at least one font installed.
RUN apt-get update \
    && apt-get install -y --no-install-recommends fontconfig fonts-dejavu-core \
    && rm -rf /var/lib/apt/lists/*
# Run as an ordinary user, not as root.
RUN useradd --create-home appuser
USER appuser
WORKDIR /home/appuser
COPY --from=build /app/target/pdf-to-excel.jar app.jar

# Let Java use up to 70% of the container's memory, so it fits small plans (0.5 GB on Railway Free).
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -Djava.awt.headless=true"
# Railway (and most hosts) tell the app which port to use through the PORT variable.
EXPOSE 8080
CMD ["java", "-jar", "app.jar"]
