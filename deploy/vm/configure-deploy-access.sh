#!/usr/bin/env bash
# Idempotent CI/deploy setup: repo ownership, git SSH, deploy SSH key, sudoers.
# Run as root (from bootstrap-vm.sh or deploy-on-vm.sh).
set -euo pipefail

if [[ "${EUID}" -ne 0 ]]; then
  echo "Please run as root (sudo)." >&2
  exit 1
fi

APP_USER="${APP_USER:-appuser}"
APP_GROUP="${APP_GROUP:-${APP_USER}}"
SRC_DIR="${SRC_DIR:-/opt/teacher-helper}"
DEPLOY_SCRIPT="${DEPLOY_SCRIPT:-${SRC_DIR}/deploy/vm/deploy-on-vm.sh}"
GITHUB_REPO="${GITHUB_REPO:-}"
SSH_KEY_PATH="${SSH_KEY_PATH:-}"
SETUP_NOTES="/etc/teacher-helper/github-actions-setup.txt"

if ! id -u "${APP_USER}" >/dev/null 2>&1; then
  echo "User ${APP_USER} does not exist. Create it first (bootstrap-vm.sh)." >&2
  exit 1
fi

APP_HOME="$(getent passwd "${APP_USER}" | cut -d: -f6)"
if [[ -z "${APP_HOME}" || ! -d "${APP_HOME}" ]]; then
  echo "Could not resolve home directory for ${APP_USER}." >&2
  exit 1
fi

if [[ -z "${SSH_KEY_PATH}" ]]; then
  SSH_KEY_PATH="${APP_HOME}/.ssh/github_deploy"
fi

echo "Configuring deploy access for user ${APP_USER}..."

install -d -m 0700 -o "${APP_USER}" -g "${APP_GROUP}" "${APP_HOME}/.ssh"

if [[ ! -f "${SSH_KEY_PATH}" ]]; then
  echo "Generating SSH deploy key at ${SSH_KEY_PATH}..."
  sudo -u "${APP_USER}" ssh-keygen -t ed25519 -N "" -f "${SSH_KEY_PATH}" -C "github-actions-${APP_USER}@$(hostname -s)"
fi
chmod 600 "${SSH_KEY_PATH}"
chmod 644 "${SSH_KEY_PATH}.pub"
chown "${APP_USER}:${APP_GROUP}" "${SSH_KEY_PATH}" "${SSH_KEY_PATH}.pub"

AUTH_KEYS="${APP_HOME}/.ssh/authorized_keys"
PUB_KEY_CONTENT="$(cat "${SSH_KEY_PATH}.pub")"
if [[ ! -f "${AUTH_KEYS}" ]] || ! grep -qF "${PUB_KEY_CONTENT}" "${AUTH_KEYS}" 2>/dev/null; then
  echo "Adding deploy public key to ${AUTH_KEYS} (GitHub Actions SSH in)..."
  echo "${PUB_KEY_CONTENT}" >> "${AUTH_KEYS}"
fi
chmod 600 "${AUTH_KEYS}"
chown "${APP_USER}:${APP_GROUP}" "${AUTH_KEYS}"

SSH_CONFIG="${APP_HOME}/.ssh/config"
if [[ ! -f "${SSH_CONFIG}" ]] || ! grep -q '^Host github.com$' "${SSH_CONFIG}" 2>/dev/null; then
  echo "Writing ${SSH_CONFIG} for git@github.com..."
  sudo -u "${APP_USER}" tee -a "${SSH_CONFIG}" >/dev/null <<EOF
Host github.com
  HostName github.com
  User git
  IdentityFile ${SSH_KEY_PATH}
  IdentitiesOnly yes
EOF
fi
chmod 600 "${SSH_CONFIG}"
chown "${APP_USER}:${APP_GROUP}" "${SSH_CONFIG}"

if [[ -d "${SRC_DIR}" ]]; then
  echo "Setting ownership of ${SRC_DIR} to ${APP_USER}:${APP_GROUP}..."
  chown -R "${APP_USER}:${APP_GROUP}" "${SRC_DIR}"

  sudo -u "${APP_USER}" git config --global --add safe.directory "${SRC_DIR}" 2>/dev/null || true

  if [[ -d "${SRC_DIR}/.git" ]]; then
    if [[ -z "${GITHUB_REPO}" ]]; then
      ORIGIN_URL="$(sudo -u "${APP_USER}" git -C "${SRC_DIR}" remote get-url origin 2>/dev/null || true)"
      case "${ORIGIN_URL}" in
        git@github.com:*)
          GITHUB_REPO="${ORIGIN_URL#git@github.com:}"
          GITHUB_REPO="${GITHUB_REPO%.git}"
          ;;
        https://github.com/*)
          GITHUB_REPO="${ORIGIN_URL#https://github.com/}"
          GITHUB_REPO="${GITHUB_REPO%.git}"
          ;;
      esac
    fi

    if [[ -n "${GITHUB_REPO}" ]]; then
      SSH_ORIGIN="git@github.com:${GITHUB_REPO}.git"
      CURRENT="$(sudo -u "${APP_USER}" git -C "${SRC_DIR}" remote get-url origin 2>/dev/null || true)"
      if [[ "${CURRENT}" != "${SSH_ORIGIN}" ]]; then
        echo "Setting git remote origin to ${SSH_ORIGIN}..."
        sudo -u "${APP_USER}" git -C "${SRC_DIR}" remote set-url origin "${SSH_ORIGIN}"
      fi
    else
      echo "WARN: Could not detect GitHub repo. Set GITHUB_REPO=blackwhissh/teacher-helper and re-run." >&2
    fi
  fi
fi

SUDOERS_FILE="/etc/sudoers.d/teacher-helper-deploy"
DEPLOY_SCRIPT_ABS="$(readlink -f "${DEPLOY_SCRIPT}" 2>/dev/null || echo "${DEPLOY_SCRIPT}")"
SUDOERS_LINE="${APP_USER} ALL=(ALL) NOPASSWD: /usr/bin/bash ${DEPLOY_SCRIPT_ABS}"
if [[ ! -f "${SUDOERS_FILE}" ]] || ! grep -qF "${SUDOERS_LINE}" "${SUDOERS_FILE}" 2>/dev/null; then
  echo "Configuring passwordless sudo for deploy script..."
  echo "${SUDOERS_LINE}" > "${SUDOERS_FILE}"
  chmod 440 "${SUDOERS_FILE}"
fi
visudo -cf "${SUDOERS_FILE}" >/dev/null

install -d -m 0750 /etc/teacher-helper
{
  echo "Teacher Helper — GitHub Actions one-time setup"
  echo "Generated: $(date -u +"%Y-%m-%dT%H:%M:%SZ")"
  echo ""
  echo "GitHub repository secrets:"
  echo "  VM_HOST     = this VM external IP or DNS"
  echo "  VM_USER     = ${APP_USER}"
  echo "  VM_PORT     = 22 (optional)"
  echo "  VM_SSH_KEY  = private key file: ${SSH_KEY_PATH}"
  echo ""
  echo "Repo → Settings → Deploy keys → Add deploy key (read-only):"
  cat "${SSH_KEY_PATH}.pub"
  echo ""
  echo "After adding the deploy key, test on the VM:"
  echo "  sudo -u ${APP_USER} ssh -T git@github.com"
  echo "  sudo -u ${APP_USER} git -C ${SRC_DIR} fetch origin"
} > "${SETUP_NOTES}"
chmod 640 "${SETUP_NOTES}"

echo "Deploy access configured."
echo "See ${SETUP_NOTES} for GitHub Deploy key and Actions secrets."
