# Teacher Helper

Teacher Helper is a bilingual web application for Newton Free School teachers. It helps staff keep profiles for learners who need extra support, then generate classroom materials from teacher-provided text using Google Vertex AI Gemini. The current product focus is special-student profiles and a custom-prompt workspace with screenshot OCR, ready-made adaptation prompts, verification, PDF export, and teacher feedback.

The interface is available in English and Georgian.

## Who it is for

- Classroom teachers adapting reading material, tasks, and home communication for individual learners
- Learning-support staff who maintain student profiles used as generation context
- School staff reviewing prompt quality through stored teacher feedback

## Implemented features

These features are present in the current `main` codebase.

### Sign-in and access control

- Email/password login with JWT stored in the browser
- Stateless Spring Security API: `/auth/**`, Swagger, and health endpoints are public; `/api/**` requires a valid token
- Teacher-scoped data: student profiles, unit plans, adaptations, and the prompt-feedback list/detail views are limited to the signed-in teacher. The analytics endpoint aggregates feedback across teachers
- Roles `TEACHER` and `ADMIN`; `GET /api/admin/users` requires `ADMIN`
- Account registration is available through `POST /auth/register` (password minimum 8 characters). The web UI currently has a login page only

### Special student profiles

Teachers can create, edit, list, and delete profiles used as optional context for generation:

- Student name, program (`IB MYP`, `IB PYP`, `IB DP`, `Standard`), and grade/year (`Year 1`–`Year 12`)
- One or more primary conditions: autism (ASD), ADHD, dyslexia, sensory processing difficulties, executive function difficulties, speech and language needs, developmental coordination (DCD)
- Strengths, interests, learning/sensory profile, accommodations, notes for AI, and preferred language (`EN` or `KA`)

### Custom prompts (primary teacher workflow)

The Custom prompts page is the main generation workspace:

- Optional student profile, output language, and generation mode (`strict`, `balanced`, `creative`)
- Analysis and translation model pickers loaded from `GET /api/ai/models`
- Paste source material, or upload textbook screenshots and extract English/Georgian text in the browser with Tesseract.js
- Ready-made prompt chips:
  - Adapt text for accessible reading (narrative, expository, or procedural material type)
  - Student-friendly glossary
  - Guided reading questions
  - Alternative assessment formats
  - Step-by-step task breakdown
  - Visual / graphic organizers
  - Reading guide / scaffold
  - Multi-sensory activity ideas
  - Note to parents
- Free-form task prompt if a chip is not used
- Markdown preview of the generated result, verification report, and the model/role used
- PDF download of the generated material (Noto Sans fonts bundled for Unicode/Georgian text)
- In-page feedback: Good / Needs improvement, reason tags, and an optional comment

Generation is not a single model call. The backend runs a generate → deterministic checks → judge → revise loop (up to the configured retry count) and records each run for later feedback.

### Prompt feedback review

- Paginated list of the teacher’s submitted feedback, including verdict, reasons, language, prompt version, and model used
- Detail view with the original task, generated content, and stored verification snapshot
- Backend analytics endpoint `GET /api/adaptations/custom/feedback/analytics` (approval rate by prompt version, negative feedback by language, top negative reason tags). It aggregates stored feedback across teachers. The current UI does not render this analytics payload

### Backend capabilities not currently in the web navigation

The API and some unused frontend pages still implement unit-plan and assignment flows. They are not linked from the current app routes (`frontend/src/main.tsx`):

- Unit plan CRUD and PDF upload/parsing (`/api/unit-plans`, `/api/unit-plans/upload-pdf`)
- Assignment PDF upload and create-from-text (`/api/unit-plans/upload-assignment-pdf`, `/api/unit-plans/create-assignment-from-text`)
- Adapt a stored unit/assignment for one or more student profiles (`POST /api/adaptations/internal`) and download those adaptations as PDF

Dashboard copy still mentions unit-plan upload and adapted unit plans as later work. Treat those as backend/API features unless the hidden pages are wired back into the router.

### Observability and API docs

- Spring Boot Actuator: `/actuator/health`, `/actuator/info`
- Vertex AI connection check: `GET /api/vertex-ai/test`
- OpenAPI / Swagger UI: `/swagger-ui.html`

## Technology stack

| Layer | Stack |
| --- | --- |
| Backend | Java, Spring Boot 4.0.2, Spring Web, Spring Security, Spring Data JPA, Bean Validation, Actuator |
| Auth | JWT via JJWT 0.12.5, BCrypt password hashing |
| API docs | springdoc-openapi 3.0.1 |
| AI | Spring AI 2.0.0-M2 Vertex AI Gemini starter; Google Vertex AI Gemini chat models |
| Default models | Analysis: `gemini-3.1-pro-preview`. Translation: `gemini-2.5-flash`. Fallback generation model: `gemini-2.5-flash` |
| PDF | Apache PDFBox 3.0.3, CommonMark 0.24.0, bundled Noto Sans fonts |
| Database | PostgreSQL (Hibernate `ddl-auto: update`) |
| Frontend | React 19, TypeScript, Vite 7, React Router 7, Axios |
| Frontend extras | `react-markdown` + `remark-gfm` for previews; Tesseract.js 6 for screenshot OCR (`eng`, `kat`) |
| Deployment | Ubuntu VM, Nginx, systemd, PostgreSQL on the same VM, GitHub Actions |

`pom.xml` sets `java.version` to 21. CI (`.github/workflows/deploy.yml`) and `deploy/vm/bootstrap-vm.sh` install/use JDK 21. The same POM currently sets Maven compiler source/target to 23, so a local JDK newer than 21 may be required to compile until those values are aligned.

Node.js 22 is used by CI and the VM bootstrap script.

## Repository structure

```text
teacher-helper/
├── backend/teacher-helper/     Spring Boot API
│   ├── src/main/java/...       Auth, security, students, units, adaptations, AI
│   ├── src/main/resources/     application.yml, PDF fonts, unit-plan PDF heading map
│   └── src/test/java/...       Unit and application tests
├── frontend/                   React + Vite SPA
│   └── src/pages/              Login, dashboard, students, custom prompts, feedback
├── deploy/vm/                  VM bootstrap, systemd, Nginx, env example, deploy script
├── .github/workflows/deploy.yml
├── DEPLOY_GCP_VM.md            Full GCP VM deployment guide
├── run-app.ps1                 Windows helper to start backend and frontend
└── README.md
```

Planning notes such as `PROJECT_DOCUMENTATION.md` describe earlier intended scope. Prefer this README and the source tree for what is implemented.

## Local setup

### Prerequisites

- JDK (CI uses 21; see the compiler note above)
- Maven, or the included `backend/teacher-helper/mvnw`
- Node.js 22 and npm
- PostgreSQL
- A Google Cloud project with Vertex AI enabled, plus Application Default Credentials or a service-account JSON key

### Database

Create a database and user that match your environment variables. Local defaults in `application.yml` are:

- URL: `jdbc:postgresql://localhost:5432/teacher_helper`
- Username: `postgres`
- Password: `12345678`

Hibernate creates/updates tables on startup (`ddl-auto: update`). There is no seed user; register one through the API after the backend starts.

### Backend configuration

The backend reads environment variables (defaults in `backend/teacher-helper/src/main/resources/application.yml`):

| Variable | Purpose |
| --- | --- |
| `DB_URL` | JDBC URL |
| `DB_USERNAME` | Database user |
| `DB_PASSWORD` | Database password |
| `JWT_SECRET` | HMAC secret for JWTs |
| `JWT_EXPIRATION_MILLIS` | Token lifetime (default 30 days) |
| `VERTEX_PROJECT_ID` | GCP project id |
| `VERTEX_LOCATION` | Vertex region (default `europe-southwest1`) |
| `VERTEX_API_ENDPOINT` | Vertex API host |
| `VERTEX_CREDENTIALS_URI` | Optional credentials file URI; leave empty to use ADC |
| `AI_MODEL_ANALYSIS` / `APP_AI_MODELS_ANALYSIS` | Default analysis model |
| `AI_MODEL_TRANSLATION` / `APP_AI_MODELS_TRANSLATION` | Default translation model |
| `CORS_ALLOWED_ORIGINS` | Comma-separated browser origins (default `http://localhost:5173`) |
| `STRICT_PROMPT_V2_ENABLED` | Strict custom-prompt verification (default `true`) |

For local Vertex AI access, either:

```bash
gcloud auth application-default login
```

or set `GOOGLE_APPLICATION_CREDENTIALS` / `VERTEX_CREDENTIALS_URI` to a service-account key with Vertex AI access. Do not commit key files; `backend/teacher-helper/teacher-helper-*.json` is gitignored.

### Run the backend

```bash
cd backend/teacher-helper
./mvnw spring-boot:run
```

The API listens on `http://localhost:8080`.

Register a teacher (no registration screen in the UI):

```bash
curl -X POST http://localhost:8080/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"email":"teacher@example.com","password":"change-me-now","fullName":"Example Teacher"}'
```

### Run the frontend

```bash
cd frontend
npm install
npm run dev
```

Vite serves the UI at `http://localhost:5173` and calls `http://localhost:8080` unless `VITE_API_URL` is set. For production builds, `frontend/.env.production.example` leaves `VITE_API_URL` empty so the SPA uses the same origin (Nginx proxies `/api` and `/auth`).

On Windows, `run-app.ps1` starts both processes. Pass `-InstallDependencies` to run `npm install` first.

### Tests and production frontend build

```bash
# Backend tests need PostgreSQL and the DB_* variables used by CI
mvn -B -f backend/teacher-helper/pom.xml test

cd frontend
npm ci
npm run build
```

## Deployment

Production is a single GCP VM:

- Nginx serves the built frontend from `/var/www/teacher-helper` and proxies `/api`, `/auth`, Swagger, and Actuator to the backend on port 8080
- The Spring Boot JAR runs as systemd unit `teacher-helper` with environment from `/etc/teacher-helper/teacher-helper.env`
- PostgreSQL runs on the same VM
- Vertex AI uses the VM service account (ADC) when `VERTEX_CREDENTIALS_URI` is empty

Follow [DEPLOY_GCP_VM.md](./DEPLOY_GCP_VM.md) for VM creation, `deploy/vm/bootstrap-vm.sh`, GitHub Actions secrets (`VM_HOST`, `VM_USER`, `VM_SSH_KEY`, optional `VM_PORT`), and optional HTTPS.

Copy and edit the production env template:

```bash
sudo cp deploy/vm/teacher-helper.env.example /etc/teacher-helper/teacher-helper.env
```

Pushes to `main` run `.github/workflows/deploy.yml`: backend tests against PostgreSQL 16, frontend production build, then SSH deploy (`git pull` + `deploy/vm/deploy-on-vm.sh`). The workflow can also be started manually.

## License

No license file is present in this repository.
