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
4. Open firewall:
   - `80/tcp` and `443/tcp` (public)
   - `22/tcp` only from trusted IPs

## 2) Connect and bootstrap VM packages

SSH into VM and run:

```bash
sudo apt-get update
sudo apt-get install -y git
```

Clone your repository under `/opt/teacher-helper` and run:

```bash
sudo bash /opt/teacher-helper/deploy/vm/bootstrap-vm.sh
```

This script installs Java 21, Maven, Node.js LTS, Nginx, PostgreSQL, creates deployment folders, and configures a local Postgres database/user.

## 3) Configure app environment

Copy and edit environment file:

```bash
sudo cp /opt/teacher-helper/deploy/vm/teacher-helper.env.example /etc/teacher-helper/teacher-helper.env
sudo chmod 600 /etc/teacher-helper/teacher-helper.env
sudo nano /etc/teacher-helper/teacher-helper.env
```

Set secure values for:
- `DB_PASSWORD`
- `JWT_SECRET`
- `CORS_ALLOWED_ORIGINS`
- `VERTEX_PROJECT_ID`

If you are using ADC via VM service account, keep `VERTEX_CREDENTIALS_URI` empty.

Optional: configure Vertex region and Gemini model IDs via YAML (no JAR rebuild):

```bash
sudo cp /opt/teacher-helper/deploy/vm/application-override.yml.example /etc/teacher-helper/application-override.yml
sudo chmod 600 /etc/teacher-helper/application-override.yml
sudo nano /etc/teacher-helper/application-override.yml
```

Restart the backend after edits: `sudo systemctl restart teacher-helper`.

## 4) Install systemd + Nginx config

```bash
sudo cp /opt/teacher-helper/deploy/vm/teacher-helper.service /etc/systemd/system/teacher-helper.service
sudo cp /opt/teacher-helper/deploy/vm/nginx-teacher-helper.conf /etc/nginx/sites-available/teacher-helper
sudo ln -sf /etc/nginx/sites-available/teacher-helper /etc/nginx/sites-enabled/teacher-helper
sudo rm -f /etc/nginx/sites-enabled/default
sudo nginx -t
sudo systemctl daemon-reload
sudo systemctl enable teacher-helper
sudo systemctl restart nginx
```

## 5) First deployment

```bash
cd /opt/teacher-helper
sudo bash deploy/vm/deploy-on-vm.sh
```

Check status:

```bash
sudo systemctl status teacher-helper
curl -f http://localhost:8080/actuator/health
curl -I http://localhost/
```

## 6) GitHub Actions CI/CD

Add these GitHub repository secrets:
- `VM_HOST` (public IP or DNS)
- `VM_USER` (SSH user, e.g. `appuser`)
- `VM_SSH_KEY` (private key for that user)
- optional: `VM_PORT` (default is 22)

Workflow file is provided at `.github/workflows/deploy.yml`.  
On each push to `main`, it runs backend tests + frontend build, then SSH deploys to VM and restarts services.

## 7) Optional HTTPS

After DNS points to the VM:

```bash
sudo apt-get install -y certbot python3-certbot-nginx
sudo certbot --nginx -d your-domain.com -d www.your-domain.com
```
