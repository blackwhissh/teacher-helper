#!/usr/bin/env bash
set -euo pipefail

if [[ "${EUID}" -ne 0 ]]; then
  echo "Please run as root (sudo)." >&2
  exit 1
fi

APP_USER="${APP_USER:-appuser}"
APP_GROUP="${APP_GROUP:-appuser}"
DB_NAME="${DB_NAME:-teacher_helper}"
DB_USER="${DB_USER:-teacher_helper_app}"
DB_PASSWORD="${DB_PASSWORD:-change-me-strong-password}"

echo "Installing base packages..."
apt-get update
apt-get install -y curl gnupg ca-certificates lsb-release software-properties-common git rsync unzip ufw

echo "Installing Java 21, Maven, Nginx, PostgreSQL..."
apt-get install -y openjdk-21-jdk maven nginx postgresql postgresql-contrib

echo "Installing Node.js 22 LTS..."
install -d -m 0755 /etc/apt/keyrings
curl -fsSL https://deb.nodesource.com/gpgkey/nodesource-repo.gpg.key \
  | gpg --dearmor -o /etc/apt/keyrings/nodesource.gpg
echo "deb [signed-by=/etc/apt/keyrings/nodesource.gpg] https://deb.nodesource.com/node_22.x nodistro main" \
  > /etc/apt/sources.list.d/nodesource.list
apt-get update
apt-get install -y nodejs

echo "Creating app user and directories..."
if ! id -u "${APP_USER}" >/dev/null 2>&1; then
  useradd --system --create-home --shell /bin/bash "${APP_USER}"
fi
groupadd -f "${APP_GROUP}"
usermod -a -G "${APP_GROUP}" "${APP_USER}"

install -d -o "${APP_USER}" -g "${APP_GROUP}" /opt/teacher-helper/backend
install -d -o "${APP_USER}" -g "${APP_GROUP}" /opt/teacher-helper/frontend
install -d -o "${APP_USER}" -g "${APP_GROUP}" /opt/teacher-helper/src
install -d -o "${APP_USER}" -g "${APP_GROUP}" /var/www/teacher-helper
install -d -m 0750 /etc/teacher-helper

echo "Configuring local PostgreSQL database and user..."
sudo -u postgres psql -v ON_ERROR_STOP=1 <<SQL
DO \$\$
BEGIN
   IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = '${DB_USER}') THEN
      CREATE ROLE ${DB_USER} LOGIN PASSWORD '${DB_PASSWORD}';
   END IF;
END
\$\$;
SQL

sudo -u postgres psql -v ON_ERROR_STOP=1 <<SQL
DO \$\$
BEGIN
   IF NOT EXISTS (SELECT FROM pg_database WHERE datname = '${DB_NAME}') THEN
      CREATE DATABASE ${DB_NAME} OWNER ${DB_USER};
   END IF;
END
\$\$;
SQL

sudo -u postgres psql -v ON_ERROR_STOP=1 <<SQL
GRANT ALL PRIVILEGES ON DATABASE ${DB_NAME} TO ${DB_USER};
SQL

echo "Restricting PostgreSQL to localhost..."
PG_CONF="$(sudo -u postgres psql -t -P format=unaligned -c 'SHOW config_file;')"
PG_HBA="$(sudo -u postgres psql -t -P format=unaligned -c 'SHOW hba_file;')"
sed -i "s/^#\?listen_addresses.*/listen_addresses = 'localhost'/g" "${PG_CONF}"
if ! grep -q "^host\\s\\+all\\s\\+all\\s\\+127\\.0\\.0\\.1/32\\s\\+scram-sha-256" "${PG_HBA}"; then
  echo "host all all 127.0.0.1/32 scram-sha-256" >> "${PG_HBA}"
fi
systemctl restart postgresql

echo "Enabling firewall rules (OpenSSH, Nginx Full)..."
ufw allow OpenSSH || true
ufw allow 'Nginx Full' || true
ufw --force enable || true

echo "Bootstrap complete."
echo "Next steps:"
echo "1) Copy /opt/teacher-helper/src/deploy/vm/teacher-helper.env.example to /etc/teacher-helper/teacher-helper.env"
echo "2) Install systemd and nginx configs from deploy/vm/"
echo "3) Run deploy script: sudo bash /opt/teacher-helper/src/deploy/vm/deploy-on-vm.sh"
