#!/usr/bin/env bash
set -euo pipefail

if [[ "${EUID}" -ne 0 ]]; then
  echo "Please run as root (sudo)." >&2
  exit 1
fi

SRC_DIR="${SRC_DIR:-/opt/teacher-helper}"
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

CONFIGURE_SCRIPT="${SRC_DIR}/deploy/vm/configure-deploy-access.sh"
if [[ -f "${CONFIGURE_SCRIPT}" ]]; then
  APP_USER="${APP_USER:-appuser}"
  if [[ -f /etc/systemd/system/${SERVICE_NAME}.service ]]; then
    APP_USER="$(grep -E '^User=' /etc/systemd/system/${SERVICE_NAME}.service | head -n 1 | cut -d= -f2 || echo "${APP_USER}")"
  fi
  APP_GROUP="${APP_GROUP:-${APP_USER}}"
  echo "Ensuring deploy/git access for ${APP_USER}..."
  GITHUB_REPO="${GITHUB_REPO:-}" SRC_DIR="${SRC_DIR}" APP_USER="${APP_USER}" APP_GROUP="${APP_GROUP}" \
    bash "${CONFIGURE_SCRIPT}"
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
 
echo "Waiting for backend health endpoint..."
HEALTH_URL="${HEALTH_URL:-http://localhost:8080/actuator/health}"
MAX_ATTEMPTS="${MAX_ATTEMPTS:-30}"
SLEEP_SECONDS="${SLEEP_SECONDS:-2}"
attempt=1
until curl -fsS "${HEALTH_URL}" >/dev/null; do
  if [[ "${attempt}" -ge "${MAX_ATTEMPTS}" ]]; then
    echo "Backend did not become healthy after $((MAX_ATTEMPTS * SLEEP_SECONDS)) seconds." >&2
    echo "---- systemctl status ${SERVICE_NAME} ----" >&2
    systemctl --no-pager --full status "${SERVICE_NAME}" >&2 || true
    echo "---- journalctl (${SERVICE_NAME}, last 120 lines) ----" >&2
    journalctl -u "${SERVICE_NAME}" -n 120 --no-pager >&2 || true
    exit 1
  fi
  sleep "${SLEEP_SECONDS}"
  attempt=$((attempt + 1))
done

echo "Deployment finished successfully."
