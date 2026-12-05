# Autograder Platform — Documentation Technique Complète

Ce document décrit en détail l'architecture, le modèle de données, les mécanismes de sécurité, le moteur d'exécution isolée, la notation, la détection de plagiat, l'API REST/SSE et la stratégie de tests du backend **Autograder**.

---

## 1. Vue d'ensemble & Stack Technique

- **Langage & Runtime** : Java `21` (Temurin)
- **Framework** : Spring Boot `3.5.16` (monolithe modulaire organisé par fonctionnalité)
- **Base de données & Migrations** : PostgreSQL `16` + Spring Data JPA (`ddl-auto: validate`, `open-in-view: false`) + Flyway (migrations incrémentales `V0` à `V4`)
- **Sécurité** : Spring Security + JJWT `0.13.0` (HS256) + BCrypt + Caffeine `3.2.4` (rate limiting borné)
- **Archives & YAML** : Apache Commons Compress `1.28.0` + Jackson Dataformat YAML + Jakarta Bean Validation
- **Sandbox d'exécution** : `docker-java` `3.7.1` (`httpclient5`) + implémentation locale `ProcessBuilder` activable par profil/propriété
- **Streaming temps réel** : Server-Sent Events (`SseEmitter`) avec persistance en base et reprise `Last-Event-ID`
- **Documentation API** : `springdoc-openapi-starter-webmvc-ui` `2.10.1` (désactivé en profil `prod`)
- **Tests** : JUnit 5, Mockito, MockMvc, Testcontainers (`postgres:16-alpine`) et tests d'intégration Docker réels

---

## 2. Architecture des packages (`com.nounou.autograder`)

```text
com.nounou.autograder
├── common/
│   ├── archive/        ArchiveProperties, StorageProperties, SecureZipService
│   ├── config/         OpenApiConfig
│   ├── exception/      AutograderException + sous-classes métier, GlobalExceptionHandler (ProblemDetail + traceId)
│   ├── validation/     @Utf8ByteSize, Utf8ByteSizeValidator (borne BCrypt 72 octets)
│   └── web/            TraceIdFilter (MDC + X-Trace-Id), ProblemDetailFactory
├── security/           SecurityProperties, JwtService, JwtAuthenticationFilter, AuthenticatedUser,
│                       ClientIpResolver, AttemptRateLimiter, LoginAttemptService, JoinAttemptService,
│                       ProblemDetailAuthenticationEntryPoint, ProblemDetailAccessDeniedHandler, SecurityConfig
├── user/               User, Role, UserRepository, EmailNormalizer, AuthService, UserService,
│                       AuthController, AdminUserController, BootstrapAdminProperties, AdminBootstrapRunner, dto/*
├── course/             Course, Enrollment, CourseRepository, EnrollmentRepository, CourseService, CourseController, dto/*
├── assignment/         Assignment, AssignmentConfig, AssignmentConfigParser, AssignmentRepository,
│                       AssignmentService, AssignmentController, dto/*
├── submission/         Submission, SubmissionStatus, ExecutionLog, SubmissionRepository, ExecutionLogRepository,
│                       AsyncConfig, SseLogBroker, SubmissionExecutionWorker, SubmissionService,
│                       SubmissionController, SubmissionRecoveryRunner, dto/*
├── execution/          SandboxRunner (interface), ExecutionRequest, ExecutionResult, ExecutionStatus,
│                       CommandTokenizer, ProcessSandboxRunner, DockerProperties, DockerSandboxRunner
├── grading/            TestResult, TestResultRepository, SurefireReportParser, LatePenaltyCalculator,
│                       GradingService, AssignmentResultsController, dto/*
└── plagiarism/         PlagiarismMatch, PlagiarismMatchRepository, CodeNormalizer,
                        SimilarityService, PlagiarismController, dto/*
```

---

## 3. Modèle de données & Migrations Flyway

Les migrations sont strictement incrémentales (une migration appliquée n'est jamais modifiée) :

1. **`V0__init.sql`** : validation initiale du pipeline Flyway (`SELECT 1;`).
2. **`V1__users_courses_enrollments.sql`** :
   - `users` (`id`, `email` unique normalisé, `password_hash`, `role` ∈ `TEACHER | STUDENT | ADMIN`, `created_at`)
   - `courses` (`id`, `name`, `join_code` unique, `teacher_id` FK -> `users`, `created_at`)
   - `enrollments` (`id`, `course_id`, `student_id`, `enrolled_at`, contrainte `UNIQUE(course_id, student_id)`)
3. **`V2__assignments.sql`** :
   - `assignments` (`id`, `course_id` FK, `title`, `description`, `config_yaml`, `tests_archive_path`, `deadline`, `max_submissions > 0`, `late_penalty_per_day ∈ [0, 1]`, `created_at`)
4. **`V3__submissions_grading_logs.sql`** :
   - `submissions` (`id`, `assignment_id`, `student_id`, `attempt_number > 0`, `status` ∈ `QUEUED | RUNNING | GRADED | ERROR | TIMEOUT`, `score`, `max_score`, `submitted_at`, `finished_at`, `archive_path`, `override_reason`)
   - **Index partiel unique PostgreSQL** `uq_submissions_active_per_student` sur `(assignment_id, student_id) WHERE status IN ('QUEUED', 'RUNNING')` empêchant au niveau SGBD deux soumissions simultanées d'un même étudiant sur un même devoir.
   - `test_results` (`id`, `submission_id`, `test_name`, `passed`, `points_earned`, `message`)
   - `execution_logs` (`id`, `submission_id`, `line_number`, `content`, `timestamp`, contrainte `UNIQUE(submission_id, line_number)`)
5. **`V4__plagiarism_matches.sql`** :
   - `plagiarism_matches` (`id`, `assignment_id`, `submission_a_id`, `submission_b_id`, `similarity_score ∈ [0, 1]`, `computed_at`, contrainte `submission_a_id < submission_b_id`, `UNIQUE(assignment_id, submission_a_id, submission_b_id)`)

Toutes les entités JPA utilisent uniquement `@Getter`/`@Setter` ciblés (jamais `@Data`) afin d'éviter les boucles sur les associations paresseuses et les effets de bord sur `equals`/`hashCode`.

---

## 4. Règles de sécurité & Robustesse implémentées

### 4.1 Authentification, JWT & Contrôle d'accès
- **Inscription publique (`POST /api/auth/register`)** : le DTO `RegisterRequest` ne contient aucun champ `role` ; tout champ `role` envoyé dans le JSON est ignoré et le compte est créé en `STUDENT`.
- **Création des enseignants & Admin Bootstrap** :
  - `AdminBootstrapRunner` crée un premier compte `ADMIN` au démarrage uniquement si `BOOTSTRAP_ADMIN_EMAIL` et `BOOTSTRAP_ADMIN_PASSWORD` sont définis et qu'aucun `ADMIN` n'existe déjà en base (sans jamais logger le mot de passe).
  - `POST /api/admin/users` (`@PreAuthorize("hasRole('ADMIN')")`) permet à un administrateur de provisionner les comptes `TEACHER`, `STUDENT` ou `ADMIN`.
- **Normalisation & Mots de passe** :
  - Les e-mails sont nettoyés (`trim().toLowerCase(Locale.ROOT)`) avant validation, stockage et recherche.
  - Les mots de passe sont hachés avec **BCrypt** et validés entre **8 caractères minimum** et **72 octets UTF-8 maximum** (`@Utf8ByteSize(max = 72)` pour éviter la troncature silencieuse de BCrypt).
  - Au login, un e-mail inconnu exécute quand même `passwordEncoder.matches(rawPassword, dummyHash)` et renvoie le même message `401` (`"Identifiants invalides."`) qu'un mauvais mot de passe.
- **Validation stricte du JWT** :
  - `SecurityProperties` refuse le démarrage si `JWT_SECRET` est absent, `< 256 bits` (32 octets), faible (entropie insuffisante) ou contient un motif d'exemple (`changeme`, `secret`, `REPLACE_WITH...`, etc.).
  - Tokens signés en **HS256**, valables **30 minutes**, avec `iss`, `aud` et `exp` obligatoires.
  - À la vérification, l'en-tête `alg` doit être strictement `HS256` (rejet de `alg: none`, `HS384`, etc.), `exp` est obligatoire, et `iss`/`aud` sont vérifiés.
  - `JwtAuthenticationFilter` **recharge l'utilisateur en base sur chaque requête** (`userRepository.findById(userId)`) et lit le rôle depuis la base : un utilisateur supprimé ou dont le rôle a changé voit son accès mis à jour immédiatement.
- **Rate limiting borné (Caffeine)** :
  - `LoginAttemptService` bloque après `maxAttempts` échecs (5 par défaut sur 15 min) par couple `email_normalisé + IP`. L'IP provient de `request.getRemoteAddr()`, et n'utilise `X-Forwarded-For` que si `remoteAddr` appartient à `autograder.security.trusted-proxies`.
  - `JoinAttemptService` limite les tentatives invalides sur `POST /api/courses/join` par `userId`.
- **Autorisations & Propriété dans les services** :
  - Chaque service vérifie la propriété réelle de la ressource (un `TEACHER` ne gère que ses propres cours/devoirs/résultats ; un `STUDENT` ne voit que ses cours inscrits et ses propres soumissions).
  - Le `joinCode` (généré par `SecureRandom`, 8 caractères alphanumériques) n'est retourné qu'à l'enseignant propriétaire et à l'ADMIN (`null` pour les étudiants).
  - Le chemin `testsArchivePath` n'est jamais exposé dans aucun DTO ; `configYaml` est masqué aux étudiants.
- **CORS, CSRF, Actuator, Swagger, Erreurs** :
  - CORS configuré par `CORS_ALLOWED_ORIGINS` (le démarrage échoue si `*` est configuré).
  - CSRF désactivé et justifié (API stateless Bearer JWT sans cookies de session).
  - Actuator limité strictement à `health` et `info`.
  - Swagger UI / `/v3/api-docs` désactivés lorsque le profil `prod` est actif.
  - Toutes les erreurs (y compris `401`, `403`, `429`, validation, exceptions métier et `500`) utilisent le format RFC 9457 `ProblemDetail` avec un `traceId` corrélé aux logs et des messages utilisateur en français sans fuite de stacktrace.

### 4.2 Validation des archives ZIP (`SecureZipService`)
À chaque upload (tests cachés ou code étudiant) et à chaque extraction, l'archive est inspectée via **Apache Commons Compress (`ZipFile`)** :
- Limite de taille compressée (`20 Mo` par défaut) appliquée pendant la copie du flux.
- **Rejet des liens symboliques Unix** (`entry.isUnixSymlink()` / `UnixStat.LINK_FLAG`).
- **Protection Zip Slip** : rejet de `..`, `\`, `\0`, chemins absolus `/`, et vérification que le chemin normalisé reste strictement sous le répertoire cible.
- **Limite du nombre d'entrées** (`500` fichiers max par défaut).
- **Protection Zip Bomb** : comptage réel des octets décompressés à la lecture (limite `50 Mo` par défaut) et contrôle du ratio de compression.

### 4.3 Préparation du workspace & Sandbox d'exécution
Lorsqu'une soumission est exécutée par `SubmissionExecutionWorker` :
1. Extraction sécurisée de l'archive étudiante dans un dossier temporaire isolé `${workspaceDir}/sub-{id}-{uuid}`.
2. Suppression du répertoire `src/test` potentiellement fourni par l'étudiant afin d'empêcher tout contournement ou falsification des tests.
3. Extraction sécurisée de l'archive des tests cachés de l'enseignant par-dessus le workspace.
4. Exécution via l'interface `SandboxRunner` :
   - **`ProcessSandboxRunner`** (`autograder.sandbox.mode=process`, profils `dev`/`test`) : `ProcessBuilder` sans shell (`CommandTokenizer`), capture stdout/stderr ligne par ligne, kill récursif de l'arbre de processus au timeout.
   - **`DockerSandboxRunner`** (`autograder.sandbox.mode=docker`, profil `docker`) :
     - `Memory == MemorySwap` (aucun swap)
     - `1 CPU` (`nanoCPUs = 1_000_000_000`)
     - `pidsLimit = 128`
     - `networkMode = "none"` par défaut
     - `capDrop = [ALL]`
     - `securityOpts = ["no-new-privileges:true"]`
     - Utilisateur non-root (`DOCKER_SANDBOX_USER`, ex. `1000:1000`)
     - `/tmp` monté en `tmpfs` (`rw,noexec,nosuid,size=64m`)
     - Cache Maven `.m2` monté en lecture seule (`:ro`) pour le mode offline
     - Timeout strict (`killContainerCmd`) et destruction garantie (`removeContainerCmd(..., force=true)`) dans un bloc `finally`.
5. Nettoyage systématique du workspace temporaire dans un bloc `finally`.
6. Au démarrage de l'application (`SubmissionRecoveryRunner`), toute soumission restée bloquée en `RUNNING` passe en `ERROR`.

---

## 5. Configuration YAML d'un devoir (`AssignmentConfig`)

Format attendu :
```yaml
language: java
image: maven:3.9-eclipse-temurin-21
tests:
  command: mvn -o -q test
  reportsDir: target/surefire-reports
grading:
  - test: testAddition
    points: 2
  - test: testDivisionParZero
    points: 3
limits:
  timeoutSeconds: 30
  memoryMb: 256
  network: false
```

Validations appliquées par `AssignmentConfigParser` :
- Protection anti-bombes YAML (`LoaderOptions` avec `maxAliasesForCollections = 10`, `allowRecursiveKeys = false`, rejet des champs inconnus).
- `language` : `java`.
- `image` : format d'image Docker valide sans espaces ni caractères spéciaux dangereux.
- `tests.command` : sans opérateurs shell (`;`, `&&`, `||`, `|`, `` ` ``, `$(`, `>`, `<`).
- `tests.reportsDir` : chemin relatif sûr (sans `..`, `/` initial ni `\`).
- `grading` : liste non vide, noms uniques, `points > 0` (<= 1000).
- `limits` : `5 <= timeoutSeconds <= 300`, `64 <= memoryMb <= 2048`.

---

## 6. Notation, Pénalités, SSE & Plagiat

- **Parsing Surefire XML (`SurefireReportParser`)** : parse `TEST-*.xml` avec désactivation complète des `DOCTYPE` et entités externes (protection **XXE**).
- **Calcul de la note (`GradingService`)** :
  - Le barème vient exclusivement du YAML du devoir.
  - **Tout test absent du rapport compte comme un échec (0 point)**.
  - Pénalité de retard (`LatePenaltyCalculator`) :
    - Si `deadline` dépassée et `latePenaltyPerDay == 0` (ou pénalité cumulée >= 100 %), la soumission est refusée (`400`).
    - Sinon : `jours_entamés = ceil((submittedAt - deadline) / 24h)` et `note_finale = points_obtenus × (1 - min(1, jours_entamés × latePenaltyPerDay))`.
- **Logs temps réel SSE (`SseLogBroker`)** :
  - Chaque ligne stdout/stderr est persistée dans `execution_logs` avec un `lineNumber` séquentiel et diffusée via `SseEmitter` (`id: <lineNumber>`, `event: log`).
  - L'en-tête `Last-Event-ID` permet au client de reprendre exactement après la dernière ligne reçue sans perte ni doublon ; un événement `event: status` clôture le flux en fin d'exécution.
- **Export CSV** : `GET /api/assignments/{id}/results/export.csv` neutralise l'injection de formules Excel/CSV (préfixe `'` devant `=`, `+`, `-`, `@`).
- **Détection de plagiat (`CodeNormalizer` & `SimilarityService`)** :
  - Lecture sécurisée des fichiers `.java` (hors `src/test/`) de la dernière soumission de chaque étudiant.
  - Suppression des commentaires (`//`, `/* ... */`) et espaces, normalisation des littéraux (`STR`, `CHR`, `NUM`), et renommage déterministe des identifiants hors mots-clés Java (`v0`, `v1`, ...).
  - Découpage en **5-grammes** de tokens et calcul de la **similarité de Jaccard** `|A ∩ B| / |A ∪ B|`, persistée dans `plagiarism_matches`.

---

## 7. Récapitulatif des Endpoints API

| Méthode & Route | Accès | Description |
|---|---|---|
| `POST /api/auth/register` | Public | Inscription étudiante (rôle forcé à `STUDENT`) |
| `POST /api/auth/login` | Public | Connexion JWT (rate-limitée par `email + IP`) |
| `POST /api/admin/users` | `ADMIN` | Création de comptes (`TEACHER`, `STUDENT`, `ADMIN`) |
| `POST /api/courses` | `TEACHER` | Création d'un cours avec `joinCode` `SecureRandom` |
| `POST /api/courses/join` | `STUDENT` | Inscription via `joinCode` (rate-limitée par utilisateur) |
| `GET /api/courses` | Authentifié | Cours de l'utilisateur (`joinCode` masqué aux étudiants) |
| `GET /api/courses/{id}` | Propriétaire / Inscrit / `ADMIN` | Détail d'un cours |
| `POST /api/courses/{id}/assignments` | `TEACHER` propriétaire / `ADMIN` | Publication d'un devoir (`metadata` + `configYaml` + `testsArchive` ZIP) |
| `GET /api/courses/{id}/assignments` | Propriétaire / Inscrit / `ADMIN` | Devoirs du cours (`configYaml` masqué aux étudiants) |
| `POST /api/assignments/{id}/submissions` | `STUDENT` inscrit | Upload ZIP asynchrone -> `202 Accepted` |
| `GET /api/submissions/{id}` | Étudiant auteur / Prof propriétaire / `ADMIN` | Statut, note finale et détail par test |
| `GET /api/submissions/{id}/logs/stream` | Étudiant auteur / Prof propriétaire / `ADMIN` | Flux SSE des logs (`Last-Event-ID` supporté) |
| `GET /api/assignments/{id}/results` | `TEACHER` propriétaire / `ADMIN` | Tableau des résultats du devoir |
| `GET /api/assignments/{id}/results/export.csv` | `TEACHER` propriétaire / `ADMIN` | Export CSV des résultats |
| `GET /api/assignments/{id}/plagiarism` | `TEACHER` propriétaire / `ADMIN` | Matrice de similarité Jaccard entre étudiants |
| `POST /api/submissions/{id}/override-grade` | `TEACHER` propriétaire / `ADMIN` | Ajustement manuel de note avec justification |

---

## 8. Couverture de tests

- **Tests unitaires** :
  - `SecurityPropertiesTest` : rejet des secrets absents, `< 256` bits, valeurs d'exemple, CORS `*`.
  - `JwtServiceTest` : HS256 valide, token expiré, signature falsifiée, `alg: none`, `HS384`, absence d'`exp`, mauvais `iss`/`aud`.
  - `LoginAttemptServiceTest` : blocage `email + IP`, réinitialisation après succès, `ClientIpResolver` avec/sans proxy de confiance.
  - `GlobalExceptionHandlerTest` : format `ProblemDetail`, `traceId`, validation Jakarta, masquage des détails techniques sur `500`.
  - `AssignmentConfigParserTest` : YAML valide, points `<= 0`, timeout/mémoire hors bornes, tests dupliqués, injection shell, `reportsDir` non relatif.
  - `SecureZipServiceTest` : archive valide, Zip Slip (`..`), lien symbolique Unix, limite de fichiers, limite de taille décompressée.
  - `SurefireReportParserTest` & `GradingServiceUnitTest` : parsing Surefire, protection **XXE** (`DOCTYPE` refusé), test absent compté en échec, pénalité de retard, protection contre l'injection CSV.
  - `CodeNormalizerAndSimilarityTest` : détection à 100 % malgré renommage de variables et réécriture des commentaires.
  - `SseLogBrokerTest` : reprise `Last-Event-ID` et déduplication lors du streaming.
  - `DockerSandboxRunnerTest` : vérification de toutes les options de durcissement `HostConfig`.
- **Tests d'intégration (Testcontainers PostgreSQL + Docker réel)** :
  - `AutograderApplicationTests` : contexte Spring, migrations Flyway `V0..V4`, Actuator limité à `health` & `info`, OpenAPI disponible.
  - `ProdProfileOpenApiTest` : Swagger/OpenAPI désactivés sous profil `prod`.
  - `AuthAndCourseIntegrationTest` : rôle forcé à `STUDENT`, normalisation e-mails, login temps constant + rate limit, tokens expirés/falsifiés/`alg: none`/sans `exp`, prise en compte immédiate de suppression ou changement de rôle en base, contrôle de propriété cours et visibilité du `joinCode`.
  - `AutograderEndToEndIntegrationTest` : cycle complet de publication de devoir, soumission `202 Accepted`, suppression du `src/test` étudiant, exécution Java réelle, notation, SSE + reprise `Last-Event-ID`, `maxSubmissions`, verrou concurrent `409`, récupération `RUNNING -> ERROR`, pénalité de retard, refus après deadline, export CSV, override manuel, plagiat et nettoyage complet des workspaces temporaires.
  - `DockerSandboxRunnerIntegrationTest` : exécution réelle dans un conteneur `alpine:3.20` démontrant qu'une boucle infinie est tuée par le timeout strict et que le conteneur est détruit sans résidu.
