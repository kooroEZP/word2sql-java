#!/bin/sh
set -e

echo "[entrypoint] Starting nginx..."
nginx

echo "[entrypoint] Starting Java backend..."
exec java $JAVA_OPTS -jar /app/app.jar
