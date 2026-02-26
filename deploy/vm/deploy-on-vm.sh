#!/usr/bin/env bash
set -euo pipefail

if [[ "${EUID}" -ne 0 ]]; then
  echo "Please run as root (sudo)." >&2
  exit 1
fi

SRC_DIR="${SRC_DIR:-/opt/teacher-helper/src}"
BACKEND_DIR="${BACKEND_DIR:-/opt/teacher-helper/backend}"
WEB_ROOT="${WEB_ROOT:-/var/www/teacher-helper}"
SERVICE_NAME="${SERVICE_NAME:-teacher-helper}"

if [[ ! -d "${SRC_DIR}/backend/teacher-helper" ]]; then
  echo "Backend directory not found under ${SRC_DIR}." >&2
  exit 1
fi

if [[ ! -d "${SRC_DIR}/frontend" ]]; then
  echo "Frontend directory not found under ${SRC_DIR}." >&2
  exit 1
fi

echo "Building backend..."
pushd "${SRC_DIR}/backend/teacher-helper" >/dev/null
mvn -B clean package -DskipTests
BACKEND_JAR="$(ls target/*.jar | head -n 1)"
install -m 0644 "${BACKEND_JAR}" "${BACKEND_DIR}/app.jar"
popd >/dev/null

echo "Building frontend..."
pushd "${SRC_DIR}/frontend" >/dev/null
npm ci
npm run build
rsync -a --delete dist/ "${WEB_ROOT}/"
popd >/dev/null

echo "Restarting services..."
systemctl daemon-reload
systemctl restart "${SERVICE_NAME}"
systemctl reload nginx
 
echo "Deployment finished successfully."
