#!/usr/bin/env bash
# Install systemd unit and nginx site using APP_USER.
set -euo pipefail

if [[ "${EUID}" -ne 0 ]]; then
  echo "Please run as root (sudo)." >&2
  exit 1
fi

SRC_DIR="${SRC_DIR:-/opt/teacher-helper}"
APP_USER="${APP_USER:-appuser}"
APP_GROUP="${APP_GROUP:-${APP_USER}}"
SERVICE_NAME="${SERVICE_NAME:-teacher-helper}"

if [[ ! -f "${SRC_DIR}/deploy/vm/teacher-helper.service" ]]; then
  echo "Missing ${SRC_DIR}/deploy/vm/teacher-helper.service" >&2
  exit 1
fi

echo "Installing systemd unit for user ${APP_USER}..."
sed "s/^User=appuser/User=${APP_USER}/; s/^Group=appuser/Group=${APP_GROUP}/" \
  "${SRC_DIR}/deploy/vm/teacher-helper.service" > "/etc/systemd/system/${SERVICE_NAME}.service"

cp "${SRC_DIR}/deploy/vm/nginx-teacher-helper.conf" /etc/nginx/sites-available/teacher-helper
ln -sf /etc/nginx/sites-available/teacher-helper /etc/nginx/sites-enabled/teacher-helper
rm -f /etc/nginx/sites-enabled/default
nginx -t
systemctl daemon-reload
systemctl enable "${SERVICE_NAME}"
systemctl restart nginx

echo "Systemd and nginx installed."
