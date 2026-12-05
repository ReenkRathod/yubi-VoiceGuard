FROM node:22-bookworm-slim AS web-builder

WORKDIR /app

# Copy workspace manifests and lockfile first for reproducible cached installs
COPY package.json package-lock.json tsconfig.base.json ./
COPY apps/web/package.json apps/web/package.json

RUN npm ci --workspace=@voiceguard/web --include-workspace-root --ignore-scripts

COPY apps/web/ apps/web/

RUN npm run build --workspace=@voiceguard/web

FROM maven:3.9.9-eclipse-temurin-21 AS java-builder

WORKDIR /app/backend

COPY backend/pom.xml ./pom.xml
COPY backend/voiceguard-shared/pom.xml ./voiceguard-shared/pom.xml
COPY backend/voiceguard-rule-engine/pom.xml ./voiceguard-rule-engine/pom.xml
COPY backend/voiceguard-evaluator/pom.xml ./voiceguard-evaluator/pom.xml
COPY backend/voiceguard-dataset/pom.xml ./voiceguard-dataset/pom.xml
COPY backend/voiceguard-api/pom.xml ./voiceguard-api/pom.xml

RUN mvn -B -q dependency:go-offline

COPY backend/ ./
COPY --from=web-builder /app/apps/web/dist ./voiceguard-api/src/main/resources/static

RUN mvn -B package

FROM eclipse-temurin:21-jre-jammy

WORKDIR /app

COPY --from=java-builder /app/backend/voiceguard-api/target/voiceguard-api-0.1.0-SNAPSHOT.jar /app/voiceguard.jar

ENV PORT=4000
ENV VOICEGUARD_STORAGE_MODE=memory
ENV VOICEGUARD_QUEUE_MODE=inline

EXPOSE 4000

ENTRYPOINT ["java", "-jar", "/app/voiceguard.jar"]
CMD ["--smoke"]
