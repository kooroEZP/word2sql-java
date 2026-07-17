# ============================================
# Stage 1: Build Frontend
# ============================================
FROM node:20-alpine AS frontend-builder
WORKDIR /frontend
COPY word2sql-frontend/package*.json ./
RUN npm ci --silent
COPY word2sql-frontend/ .
RUN npm run build

# ============================================
# Stage 2: Build Java Backend
# ============================================
FROM maven:3.9-eclipse-temurin-17-alpine AS java-builder
WORKDIR /build
COPY word2sql/pom.xml .
RUN mvn dependency:go-offline -B
COPY word2sql/src/ src/
RUN mvn clean package -DskipTests -B

# ============================================
# Stage 3: Runtime (Nginx + JDK)
# ============================================
FROM eclipse-temurin:17-jre-alpine

LABEL maintainer="word2sql"
LABEL description="Work2SQL - Multi-Agent Intelligent Data Analysis Assistant (Java + Frontend)"

RUN apk add --no-cache nginx

WORKDIR /app

# Copy backend JAR
COPY --from=java-builder /build/target/word2sql-1.0.0-SNAPSHOT.jar app.jar

# Copy frontend dist to nginx html
COPY --from=frontend-builder /frontend/dist /usr/share/nginx/html

# Copy nginx config
COPY word2sql/nginx.conf /etc/nginx/http.d/default.conf

# Copy entrypoint
COPY word2sql/entrypoint.sh /entrypoint.sh
RUN chmod +x /entrypoint.sh

ENV JAVA_OPTS="-Xms512m -Xmx1024m -XX:+UseG1GC"
ENV SPRING_PROFILES_ACTIVE=docker

EXPOSE 80

ENTRYPOINT ["/entrypoint.sh"]
