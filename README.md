# Autograder Platform

Full-stack automated grading platform for Java programming assignments:
- **Backend** (`src/`): Java 21 / Spring Boot 3.5.16 monolith with PostgreSQL + Flyway, JWT auth, isolated `process` / `docker` sandboxes, live SSE log streaming, Surefire XML grading, CSV export, manual grade overrides, and 5-gram Jaccard plagiarism detection.
- **Frontend** (`frontend/`): React 19 + TypeScript + Vite + Motion web app with light/dark support, drag-and-drop ZIP uploads, live SSE console, results/override views, and plagiarism matrix.

> For deep technical architecture and full API reference, see [PROJECT_DETAILS.md](PROJECT_DETAILS.md) and [docs/api-collection.http](docs/api-collection.http).

---

## Prerequisites

- **Java 21+** (Temurin / OpenJDK) & **Maven 3.9+**
- **Node.js 20+** & **npm**
- **Docker & Docker Compose** (PostgreSQL 16, Docker sandbox mode, Testcontainers)

---

## Quick Start (Full Stack)

### 1. Configure Environment
```bash
cp .env.example .env
```
Update `.env` with real values:
- `JWT_SECRET` — generate with `openssl rand -base64 48` (minimum 256 bits, no placeholder strings)
- `POSTGRES_PASSWORD` & `DB_PASSWORD` — matching PostgreSQL password
- `POSTGRES_PORT` / `DB_URL` — e.g. `5434` (`jdbc:postgresql://localhost:5434/autograder`) if `5432` is in use
- `BOOTSTRAP_ADMIN_EMAIL` & `BOOTSTRAP_ADMIN_PASSWORD` — initial `ADMIN` account (remove after first startup)

### 2. Start PostgreSQL & Backend (`:8080`)
```bash
docker compose up -d
set -a && source .env && set +a
mvn spring-boot:run
# Optional isolated Docker sandbox mode:
# mvn spring-boot:run -Dspring-boot.run.profiles=dev,docker
```

### 3. Start Frontend (`:3000`)
```bash
cd frontend
npm install
npm run dev
```
Open **http://localhost:3000** (Vite proxies `/api` and `/actuator` to `http://localhost:8080`).

- Swagger UI (disabled in `prod`): `http://localhost:8080/swagger-ui.html`
- Health Check: `http://localhost:8080/actuator/health`

---

## Using the App

1. **Admin**: Sign in with `BOOTSTRAP_ADMIN_EMAIL` / `BOOTSTRAP_ADMIN_PASSWORD` and click **Provision User** to create `TEACHER` accounts.
2. **Teacher**: Sign in, click **New Course** (copies the 8-character join code from the top bar), then **Publish Assignment** with:
   - `config.yml` (test command e.g. `mvn -o -q test`, Surefire `reportsDir`, grading rubric, timeout/memory limits)
   - `testsArchive` (`.zip` containing authoritative `pom.xml` and `src/test/...`)
3. **Student**: Switch to **Register** (creates a `STUDENT` account), click **Join Course** with the join code, open an assignment, and drop a `.zip` containing `src/main/...` to watch live SSE logs and per-test grades.
4. **Grading & Plagiarism**: Teachers can **Inspect** any submission's logs and test breakdown, **Override** grades with a reason, **Export CSV**, or open the **Plagiarism** tab for pairwise similarity scores.

---

## Running Tests & Production Build

```bash
# Backend unit + Testcontainers + Docker integration tests
mvn test

# Frontend typecheck & production bundle
cd frontend && npm run build
```
