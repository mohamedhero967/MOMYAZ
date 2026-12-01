# MOMYAZ — Smart Learning & Collaboration Platform (Backend API)

Modular monolith Spring Boot 3.4 / Java 21 backend for the MOMYAZ React Web App and Flutter Mobile App.

## Repository Layout

- [`web/`](web/) — React web app (Moaz). Place `package.json` directly here.
- [`mobile/`](mobile/) — Flutter mobile app (Diaa). Place `pubspec.yaml` directly here.
- [`docs/`](docs/) — [Phase 1 Agile plan](docs/phase-1-plan.md) and shared project documentation.

- `backend/` — Spring Boot 3.4 (Java 21) modular monolith with Maven Wrapper (`mvnw` / `mvnw.cmd`)
  - `auth` — JWT auth, refresh token rotation, logout, RBAC (`ADMIN`, `INSTRUCTOR`, `STUDENT`), profile, admin user/role management, TOTP MFA + single-use recovery codes
  - `course` — Courses, modules, lessons, enrollments, private S3-backed course materials with authorized downloads
  - `assignment` — Assignments, deadlines, late/revision policies, file submissions with revision history, instructor grading & feedback
  - `notification` — In-app notifications (read/unread) + configurable FCM push adapter
  - `ai` — Async PDF/PPTX ingestion preserving page/slide numbers, pgvector embeddings, course-scoped RAG with citations & insufficient-evidence handling, assignment hint mode
  - `quiz` — AI-generated editable MCQ + short-answer quiz drafts, publishing, student attempts (answer keys withheld), auto MCQ scoring, instructor short-answer review
  - `live` — LiveKit scheduling, authorized room tokens, role-based moderation & screen-share permissions, chat, whiteboard events, verified idempotent attendance webhooks, recording + transcription + timestamped summaries
- `docker-compose.yml` — PostgreSQL 16 + `pgvector` and MinIO (S3-compatible object storage)
- `.env.example` — Environment variable template (never commit `.env` or real keys)
- `postman/momyaz.postman_collection.json` — Importable Postman v2.1 collection

---

## Quick Start

### Option A — Full Local Stack (PostgreSQL + pgvector + MinIO via Docker Compose)

1. Copy `.env.example` to `.env` and adjust values if needed.
2. Start PostgreSQL (`pgvector/pgvector:pg16`) and MinIO:
   ```bash
   docker compose up -d
   ```
3. Run the backend (Windows PowerShell):
   ```powershell
   cd backend
   $env:SPRING_PROFILES_ACTIVE="dev"
   .\mvnw.cmd spring-boot:run
   ```
   Or on Linux/macOS:
   ```bash
   cd backend
   SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
   ```

### Option B — Zero-Docker Local Dev Mode (H2 PostgreSQL-mode + Local Storage)

Useful if Docker is not installed on your workstation:

```powershell
cd backend
$env:SPRING_PROFILES_ACTIVE="local-h2"
.\mvnw.cmd spring-boot:run
```

---

## API Documentation & Health

- **Swagger UI**: `http://localhost:8080/swagger-ui.html`
- **OpenAPI 3 JSON**: `http://localhost:8080/v3/api-docs`
- **Health Check**: `GET http://localhost:8080/api/v1/health`
- **Postman Collection**: Import `postman/momyaz.postman_collection.json`

### Local Development Demo Accounts (`dev` and `local-h2` profiles only)

| Role | Email | Password | Seeded Enrollment / Scope |
|---|---|---|---|
| `ADMIN` | `admin@momyaz.local` | `Admin123!` | Full platform access |
| `INSTRUCTOR` | `instructor@momyaz.local` | `Instructor123!` | Assigned to `CS401` and `AI302` |
| `STUDENT` | `student1@momyaz.local` | `Student123!` | Enrolled in `CS401` (Distributed Systems) |
| `STUDENT` | `student2@momyaz.local` | `Student123!` | Enrolled in `AI302` (Applied Machine Learning) |

---

## Assignment Late Submission & Revision Rules

- **Late Submissions**:
  - Compared against `assignment.dueAt` (UTC).
  - If `allowLateSubmissions = false` and `now > dueAt`, the API rejects the upload with `400 BAD_REQUEST`.
  - If `allowLateSubmissions = true` and `now > dueAt`, the submission/revision is accepted with `late = true` and `status = LATE`.
  - **Grading Penalty Application**: The instructor enters the pre-penalty `rawScore` (`0 <= rawScore <= maxScore`). If `submission.late == true` and `assignment.latePenaltyPercent > 0`, the backend applies the penalty **once**: `score = rawScore * (100 - latePenaltyPercent) / 100` (rounded to 2 decimal places, clamped to `[0, maxScore]`). Both `rawScore`, `latePenaltyAppliedPercent`, and final `score` are returned on the submission.
- **Revisions**:
  - Each upload creates an immutable entry in `submission_revisions` (`revisionNumber = 1, 2, ...`).
  - If any revision is submitted after `dueAt`, `submission.late` becomes `true`.
  - Once a submission is `GRADED`, further revisions are blocked (`409 CONFLICT`).
  - If `allowRevisions = false`, a second upload returns `409 CONFLICT`.
  - If `currentRevisionNumber >= maxRevisions`, further uploads return `400 BAD_REQUEST`.

## Course Visibility, Payments, Subscriptions & Pending Product Decisions

- **Course Publication & Archive Policy**:
  - Published, non-archived courses appear in `GET /api/v1/catalog/courses` and allow student access (enrolled or active subscriber).
  - Unpublished or archived courses are hidden from the public catalog, reject self-enrollment, and return `403 FORBIDDEN` to students while remaining fully manageable by the assigned instructor and admins.
- **Account Security & Session Revocation Policy**:
  - Every JWT includes a `tv` (`tokenVersion`) claim checked on every request.
  - Account deactivation, role change, password change, password reset, and explicit session revocation increment `tokenVersion` and revoke all active refresh tokens immediately. Reactivating a deactivated account does **not** restore previously revoked sessions.
- **Payments & Subscriptions (Sandbox Mode)**:
  - One-time course purchases (`payments`) and platform subscriptions (`subscriptions` + `subscription_plans`) are modeled separately.
  - Paid features are gated by `PAYMENTS_ENABLED=true` and default to `PAYMENT_PROVIDER=sandbox` (no live charging).
  - Enrollment is granted **only** after a verified `X-Payment-Signature` HMAC-SHA256 webhook matching the server-stored `amount` and `currency`.
  - **Pending Business Decisions** (configurable via `.env` / database): final course pricing & currency (`USD`/`EGP`), whether refunds revoke enrollment (`PAYMENT_REVOKE_ACCESS_ON_REFUND=true`), whether all paid courses allow subscription access (`course.allowSubscriptionAccess`), and production gateway selection (Stripe / Paymob).

## Database Backup & Restore (PostgreSQL)

```bash
# Backup PostgreSQL database (Docker Compose)
docker exec -t momyaz-postgres pg_dump -U momyaz -d momyaz -F c -f /tmp/momyaz-backup.dump
docker cp momyaz-postgres:/tmp/momyaz-backup.dump ./momyaz-backup.dump

# Restore PostgreSQL database
docker cp ./momyaz-backup.dump momyaz-postgres:/tmp/momyaz-backup.dump
docker exec -t momyaz-postgres pg_restore -U momyaz -d momyaz --clean --if-exists /tmp/momyaz-backup.dump
```

---

## Enabling Real External Providers

All external providers default to safe local adapters (`fake` / `noop`) so the core LMS works out of the box without credentials. If a real provider is unavailable, affected endpoints return `503 SERVICE_UNAVAILABLE` with a clear error code while core LMS endpoints remain healthy.

### 1. Google Gemini (LLM + Embeddings + Audio Transcription)
Set in `.env`:
```env
AI_PROVIDER=gemini
TRANSCRIPTION_PROVIDER=gemini
GEMINI_API_KEY=<your-real-gemini-api-key>
GEMINI_GENERATION_MODEL=gemini-2.0-flash
GEMINI_EMBEDDING_MODEL=text-embedding-004
```
Verify by uploading a PDF to a course, waiting for `indexingStatus=INDEXED`, and calling `POST /api/v1/courses/{courseId}/ai/ask`.

### 2. LiveKit (Real-Time WebRTC Rooms, Moderation, Recording & Webhooks)
Set in `.env`:
```env
LIVEKIT_PROVIDER=livekit
LIVEKIT_URL=wss://<your-project>.livekit.cloud
LIVEKIT_HTTP_URL=https://<your-project>.livekit.cloud
LIVEKIT_API_KEY=<your-livekit-api-key>
LIVEKIT_API_SECRET=<your-livekit-api-secret>
```
Configure your LiveKit Cloud / self-hosted webhook endpoint to `https://<your-domain>/api/v1/webhooks/livekit`. The backend verifies the LiveKit HS256 JWT `Authorization` header and SHA-256 request body hash before persisting attendance.

### 3. Firebase Cloud Messaging (Mobile Push Notifications for Flutter)
Set in `.env`:
```env
PUSH_PROVIDER=fcm
FCM_PROJECT_ID=<your-firebase-project-id>
FCM_SERVER_KEY=<your-fcm-oauth2-bearer-token>
```
Flutter clients register their device token via `PATCH /api/v1/me` with `{"pushDeviceToken": "<fcm-token>"}`.

---

## Running Tests & Verification

```powershell
cd backend
.\mvnw.cmd verify
```

- When **Docker is available**, `AbstractIntegrationTest` automatically boots a Testcontainers `pgvector/pgvector:pg16` database and runs all PostgreSQL Flyway migrations and native `pgvector` queries.
- When **Docker is not available**, it automatically falls back to H2 in PostgreSQL compatibility mode with Flyway + `hibernate.ddl-auto=validate` so the full Spring Boot integration test suite still runs cleanly.

## Team Workflow

Create a branch from the latest `main` for each issue, for example `web/student-login`, `mobile/student-login`, or `backend/course-api`. Push the branch, open a pull request into `main`, link the issue, and ask a teammate to review it before merging. Add each project's files directly in its assigned directory. Keep generated dependencies, build outputs, and local secrets out of Git.
