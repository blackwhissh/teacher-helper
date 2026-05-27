# Deploy Teacher Helper on GCP VM

This guide deploys the full app on one Ubuntu VM:
- React/Vite frontend served by Nginx
- Spring Boot backend as a `systemd` service
- PostgreSQL on the same VM
- Vertex AI access via VM service account (ADC)

## 1) Create the VM and service account

1. Create a service account in your GCP project with:
   - `roles/aiplatform.user`
   - optional: `roles/logging.logWriter`, `roles/monitoring.metricWriter`
2. Create an Ubuntu 22.04 VM (example machine type: `e2-medium`).
3. Attach the service account from step 1 to the VM.
4. Set VM **access scopes** to **Allow full access to all Cloud APIs** (required for Vertex AI).
5. Open firewall:
   - `80/tcp` and `443/tcp` (public)
   - `22/tcp` from GitHub Actions (often `0.0.0.0/0` for CI, or your IP for manual-only SSH)

## 2) Clone repo and bootstrap

SSH into the VM. Clone as the user that will own the app (or fix ownership in bootstrap):

```bash
sudo mkdir -p /opt/teacher-helper
sudo chown "$USER:$USER" /opt/teacher-helper
git clone git@github.com:YOUR_USER/teacher-helper.git /opt/teacher-helper
```

Run bootstrap (installs packages, Postgres, CI/git access, systemd/nginx):

```bash
cd /opt/teacher-helper
# Optional: match your SSH login user (default is appuser)
sudo APP_USER="$USER" DB_PASSWORD='your-db-password' bash deploy/vm/bootstrap-vm.sh
```

`bootstrap-vm.sh` automatically:

- Creates DB/user (fixed `CREATE DATABASE` flow)
- Sets `/opt/teacher-helper` ownership to `APP_USER`
- Generates `~/.ssh/github_deploy`, adds it to `authorized_keys`, configures `git@github.com` SSH
- Sets `git` remote to SSH when possible
- Adds passwordless `sudo` for `deploy/vm/deploy-on-vm.sh`
- Writes `/etc/teacher-helper/github-actions-setup.txt` (Deploy key + Actions secrets checklist)

## 3) Configure app environment

```bash
sudo cp /opt/teacher-helper/deploy/vm/teacher-helper.env.example /etc/teacher-helper/teacher-helper.env
sudo chmod 600 /etc/teacher-helper/teacher-helper.env
sudo nano /etc/teacher-helper/teacher-helper.env
```

Set at least:

- `DB_PASSWORD` (same value you passed to bootstrap `DB_PASSWORD` if used)
- `DB_USERNAME=teacher_helper_app`
- `JWT_SECRET`
- `VERTEX_PROJECT_ID` (your GCP project id)
- `CORS_ALLOWED_ORIGINS` (your site URL or VM IP)
- `AI_MODEL_ANALYSIS` / `AI_MODEL_TRANSLATION` (Vertex model ids for your region)

Keep `VERTEX_CREDENTIALS_URI` empty when using the VM service account (ADC).

## 4) GitHub Actions secrets

Open `/etc/teacher-helper/github-actions-setup.txt` on the VM. Then in the repo:

**Settings → Secrets → Actions**

| Secret | Value |
|--------|--------|
| `VM_HOST` | VM external IP or DNS |
| `VM_USER` | Same as bootstrap `APP_USER` (e.g. `appuser` or your login user) |
| `VM_SSH_KEY` | Contents of `~APP_USER/.ssh/github_deploy` (private key) |
| `VM_PORT` | `22` (optional) |

**Repo → Settings → Deploy keys** → add the **public** key from the setup file (read-only).

Test on the VM:

```bash
ssh -T git@github.com
cd /opt/teacher-helper && git fetch origin
```

## 5) First deployment

```bash
sudo bash /opt/teacher-helper/deploy/vm/deploy-on-vm.sh
```

`deploy-on-vm.sh` re-runs `configure-deploy-access.sh` (idempotent) before build.

Check:

```bash
sudo systemctl status teacher-helper
curl -fsS http://localhost:8080/actuator/health
curl -I http://localhost/
```

## 6) CI/CD

Workflow: `.github/workflows/deploy.yml` — on push to `main`, tests run, then SSH deploy (`git pull` + `deploy-on-vm.sh`).

Re-run access setup after changing deploy user:

```bash
sudo APP_USER=youruser GITHUB_REPO=youruser/teacher-helper bash /opt/teacher-helper/deploy/vm/configure-deploy-access.sh
```

## 7) Optional HTTPS

After DNS points to the VM:

```bash
sudo apt-get install -y certbot python3-certbot-nginx
sudo certbot --nginx -d your-domain.com -d www.your-domain.com
```

Update `CORS_ALLOWED_ORIGINS` in `/etc/teacher-helper/teacher-helper.env` and restart:

```bash
sudo systemctl restart teacher-helper
```
