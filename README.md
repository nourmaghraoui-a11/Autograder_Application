# Autograder Platform Backend

Backend monolith (Java 21 / Spring Boot 3.5.16) for automated grading of programming assignments in isolated sandboxes with live SSE log streaming, Surefire grading, CSV export, manual grade overrides, and plagiarism detection.

> For a deep dive into the architecture, security controls, data model, algorithms, and full API reference, see [PROJECT_DETAILS.md](PROJECT_DETAILS.md).

## Prerequisites

- **Java 21** (Temurin / OpenJDK 21)
- **Maven 3.9+**
- **Docker** & **Docker Compose** (PostgreSQL, Docker sandbox mode, and Testcontainers)

## Environment Configuration

1. Copy the template environment file:
   ```bash
   cp .env.example .env
   ```

2. Generate a strong JWT secret (minimum 256 bits; 384 bits recommended) and update `JWT_SECRET` in `.env`:
   ```bash
   openssl rand -base64 48
   ```
   Also replace `POSTGRES_PASSWORD`, `DB_PASSWORD`, and `BOOTSTRAP_ADMIN_PASSWORD` in `.env`.
   The application refuses to start if `JWT_SECRET` is missing, shorter than 256 bits, or still uses a placeholder/weak value.

### Key Environment Variables

| Variable | Description | Default |
|---|---|---|
| `DB_URL` | PostgreSQL JDBC URL | `jdbc:postgresql://localhost:5432/autograder` |
| `DB_USERNAME` | PostgreSQL username | `autograder` |
| `DB_PASSWORD` | PostgreSQL password | *(empty)* |
| `JWT_SECRET` | HS256 secret (>= 256 bits, no placeholders) | *(required)* |
| `JWT_EXPIRATION_MINUTES` | Access token TTL | `30` |
| `JWT_ISSUER` / `JWT_AUDIENCE` | Expected JWT `iss` and `aud` claims | `autograder-api` / `autograder-clients` |
| `CORS_ALLOWED_ORIGINS` | Comma-separated allowed origins (never `*`) | `http://localhost:3000` |
| `TRUSTED_PROXIES` | Trusted proxy IPs for `X-Forwarded-For` | *(empty — uses `remoteAddr`)* |
| `BOOTSTRAP_ADMIN_EMAIL` / `BOOTSTRAP_ADMIN_PASSWORD` | Initial `ADMIN` account created only if none exists | *(empty)* |
| `SPRING_PROFILES_ACTIVE` | Active profile (`dev`, `docker`, `prod`, `test`) | `dev` |
| `SANDBOX_MODE` | Sandbox implementation (`process` or `docker`) | `process` |
| `MAX_CONCURRENT_EXECUTIONS` | Max parallel grading executions | `2` |
| `EXECUTION_QUEUE_CAPACITY` | Bounded async execution queue size | `50` |
| `DOCKER_HOST` | Docker socket/endpoint | `unix:///var/run/docker.sock` |
| `MAVEN_M2_PATH` | Host `.m2` cache mounted `:ro` in Docker mode | `${user.home}/.m2` |
| `DOCKER_SANDBOX_USER` | Non-root `uid:gid` inside sandbox containers | `1000:1000` |

> **Security note:** Remove `BOOTSTRAP_ADMIN_EMAIL` and `BOOTSTRAP_ADMIN_PASSWORD` from `.env` after the initial admin account is created on first startup.

## Launching Locally

1. Start PostgreSQL:
   ```bash
   docker compose up -d
   ```

2. Run the application (`dev` profile uses `ProcessSandboxRunner`, `docker` profile activates `DockerSandboxRunner`):
   ```bash
   set -a && source .env && set +a
   mvn spring-boot:run
   # Or with isolated Docker sandbox execution:
   mvn spring-boot:run -Dspring-boot.run.profiles=dev,docker
   ```

3. Endpoints:
   - Swagger UI (disabled in `prod` profile): `http://localhost:8080/swagger-ui.html`
   - OpenAPI JSON (disabled in `prod` profile): `http://localhost:8080/v3/api-docs`
   - Actuator Health / Info: `http://localhost:8080/actuator/health`, `http://localhost:8080/actuator/info`

## Running Tests

Tests run with the `test` profile using Testcontainers (`postgres:16-alpine`) and real Docker daemon checks:

```bash
mvn test
```

## Quick `curl` Walkthrough

See also [docs/api-collection.http](docs/api-collection.http) for the full executable HTTP collection.

```bash
# 1. Login as bootstrapped ADMIN and provision a TEACHER
ADMIN_TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"admin@example.com","password":"YourStrongAdminPassword"}' | jq -r .accessToken)

curl -X POST http://localhost:8080/api/admin/users \
  -H "Authorization: Bearer $ADMIN_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"email":"teacher@example.com","password":"TeacherPassword123!","role":"TEACHER"}'

# 2. Register a STUDENT (any 'role' field in body is ignored)
STUDENT_TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"email":"student@example.com","password":"StudentPassword123!"}' | jq -r .accessToken)

# 3. Teacher creates a course and retrieves joinCode
TEACHER_TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"teacher@example.com","password":"TeacherPassword123!"}' | jq -r .accessToken)

COURSE_JSON=$(curl -s -X POST http://localhost:8080/api/courses \
  -H "Authorization: Bearer $TEACHER_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"name":"Algorithmique Java"}')
COURSE_ID=$(echo "$COURSE_JSON" | jq -r .id)
JOIN_CODE=$(echo "$COURSE_JSON" | jq -r .joinCode)

# 4. Student joins the course
curl -X POST http://localhost:8080/api/courses/join \
  -H "Authorization: Bearer $STUDENT_TOKEN" \
  -H "Content-Type: application/json" \
  -d "{\"joinCode\":\"$JOIN_CODE\"}"

# 5. Teacher publishes an assignment (metadata + config.yml + tests.zip)
curl -X POST "http://localhost:8080/api/courses/$COURSE_ID/assignments" \
  -H "Authorization: Bearer $TEACHER_TOKEN" \
  -F 'metadata={"title":"TP1","description":"Calculatrice","maxSubmissions":5,"latePenaltyPerDay":0.1};type=application/json' \
  -F 'configYaml=@config.yml;type=text/plain' \
  -F 'testsArchive=@tests.zip;type=application/zip'

# 6. Student submits code (returns 202 Accepted) and streams live logs via SSE
SUB_ID=$(curl -s -X POST "http://localhost:8080/api/assignments/1/submissions" \
  -H "Authorization: Bearer $STUDENT_TOKEN" \
  -F 'archive=@submission.zip;type=application/zip' | jq -r .submissionId)

curl -N -H "Authorization: Bearer $STUDENT_TOKEN" \
  "http://localhost:8080/api/submissions/$SUB_ID/logs/stream"

# 7. Check results, CSV export, manual override, and plagiarism report (TEACHER)
curl -H "Authorization: Bearer $STUDENT_TOKEN" "http://localhost:8080/api/submissions/$SUB_ID"
curl -H "Authorization: Bearer $TEACHER_TOKEN" "http://localhost:8080/api/assignments/1/results"
curl -H "Authorization: Bearer $TEACHER_TOKEN" "http://localhost:8080/api/assignments/1/results/export.csv" -o results.csv
curl -H "Authorization: Bearer $TEACHER_TOKEN" "http://localhost:8080/api/assignments/1/plagiarism"
curl -X POST "http://localhost:8080/api/submissions/$SUB_ID/override-grade" \
  -H "Authorization: Bearer $TEACHER_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"newScore":4.5,"reason":"Ajustement manuel"}'
```
