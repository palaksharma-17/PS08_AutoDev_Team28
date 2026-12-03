# AutoDev (PS08) — Reviewed AI Code Changes

AutoDev turns structured tasks from an owned repository into **bounded, tested, manually approved Draft Pull Requests** for routine application changes.

---

## Key Capabilities
- **JSON Schema Validation (`tasks.json`)**: Validates task manifests against Draft 2020-12 JSON Schema, rejects path traversal (`..`), absolute paths, protected files (`.git/`, `.github/`, `.env`, `*.pem`, `*.key`), duplicate IDs, missing anchors, and unknown prerequisites.
- **Priority & Prerequisite Ordering**: Deterministic priority-aware topological sort (Kahn's algorithm + priority queue) with cycle detection and prerequisite enforcement before execution.
- **Duplicate Run Prevention**: Blocks concurrent active runs and duplicate completed runs for identical `(project, taskKey, contentHash)` specifications (`409 Conflict`), while supporting explicit `dryRun` previews and admin/owner `force` overrides.
- **Bounded Structured Patch & Unified Diff**: Applies structured hunks (`INSERT_BEFORE`, `INSERT_AFTER`, `REPLACE`, `CREATE`, `APPEND`), enforces per-project `maxFilesPerPatch` and `maxDiffLines`, and generates colorized unified diffs.
- **Isolated Workspace & Fixed Maven Test Runner**: Copies the repository into an isolated temporary workspace, applies the patch without mutating the source repository, and runs only the fixed `mvn test -B -Dstyle.color=never` command with timeout and bounded log capture.
- **Dry Run Mode**: Validates, orders, generates and bound-checks patches and diffs without modifying the repo or pushing a PR.
- **Manual Approval Gate & GitHub Draft PR**: Holds passing runs in `AWAITING_APPROVAL` until a `REVIEWER` or `ADMIN` explicitly approves (`POST /api/runs/{id}/approve`) or rejects (`POST /api/runs/{id}/reject`) before creating a Draft Pull Request via GitHub REST API (or deterministic demo mode when `GITHUB_TOKEN` is unset).
- **Kill Switch**: Global (`ADMIN`) and project-level (`OWNER` / `ADMIN`) emergency kill switches that halt new runs (`503`), cancel queued runs, and forcibly terminate active Maven subprocesses.
- **Live SSE Event Stream & Run History**: Real-time `SseEmitter` streaming (`GET /api/runs/{id}/events`) of orchestrator logs, Maven test output, diff readiness, approvals, and full persisted run history.
- **Role-Based Access Control (JWT)**: Stateless HMAC-SHA256 JWT authentication supporting `OWNER`, `REVIEWER`, and `ADMIN` roles.

---

## Technology Stack
- **Language & Runtime**: Java 21, Spring Boot 3.4.2
- **Security**: Spring Security 6, JJWT 0.12.6 (HMAC-SHA256 Bearer + SSE query-token support), BCrypt
- **Scheduling & Streaming**: Spring `TaskScheduler` (`ThreadPoolTaskScheduler`), Spring MVC `SseEmitter`
- **Persistence & Migrations**: Spring Data JPA, Hibernate (`ddl-auto: validate`), Flyway, H2 (default embedded PostgreSQL-mode) & PostgreSQL 15+
- **Validation & Diffing**: NetworkNT JSON Schema Validator (`1.5.4`), `java-diff-utils` (`4.12`), Jackson
- **GitHub Integration**: Spring `RestClient` targeting GitHub REST API v3 (`/repos/{owner}/{repo}/pulls`, `draft: true`)
- **Frontend**: Vanilla HTML5, CSS3, ES6 Modules (`EventSource` SSE client, unified diff viewer)

---

## Folder Structure

The root directory strictly contains **only** the four component folders and `README.md`:

```text
Spring_Project/
├── frontend/
│   ├── README.md
│   └── static/
│       ├── index.html
│       ├── css/styles.css
│       └── js/
│           ├── api.js
│           ├── sse.js
│           └── app.js
├── backend/
│   ├── README.md
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/com/autodev/backend/
│       │   │   ├── AutoDevApplication.java
│       │   │   ├── config/DemoProjectSeeder.java
│       │   │   ├── controller/
│       │   │   ├── dto/
│       │   │   ├── exception/
│       │   │   ├── model/
│       │   │   ├── repository/
│       │   │   └── service/
│       │   └── resources/
│       │       ├── application.yml
│       │       ├── application-postgres.yml
│       │       ├── schemas/tasks-schema.json
│       │       └── demo-repo/
│       └── test/java/com/autodev/backend/
├── database/
│   ├── README.md
│   ├── migrations/
│   │   ├── V1__init_schema.sql
│   │   └── V2__seed_demo_data.sql
│   ├── schema/schema.sql
│   ├── scripts/
│   │   ├── init-postgres.sql
│   │   └── reset-db.sql
│   └── seed/sample-tasks.json
├── authentication/
│   ├── README.md
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/autodev/auth/
│       │   ├── config/AuthDataInitializer.java
│       │   ├── controller/AuthController.java
│       │   ├── dto/AuthDtos.java
│       │   ├── model/
│       │   ├── repository/UserAccountRepository.java
│       │   ├── security/
│       │   └── service/AuthService.java
│       └── test/java/com/autodev/auth/JwtServiceTest.java
└── README.md
```

---

## Setup, Installation & Execution

### Prerequisites
- **Java 21+**
- **Apache Maven 3.9+** (or included Maven Wrapper `./mvnw` / `mvnw.cmd` inside `backend/`)
- Optional: **PostgreSQL 15+** (H2 runs automatically out of the box)
- Optional: `GITHUB_TOKEN` environment variable for live GitHub Draft PR creation

### Build & Test
```bash
# Run full test suite (compiles authentication/, backend/, bundles frontend/ and database/)
cd backend
./mvnw test      # or: mvn test

# Test authentication module independently
cd ../authentication
mvn test
```

### Run the Application
```bash
cd backend
./mvnw spring-boot:run   # or: mvn spring-boot:run
```
Open **`http://localhost:8080/`** in your browser.

### Seeded Demo Accounts
| Role | Username | Password | Permissions |
|---|---|---|---|
| `OWNER` | `owner` | `owner123` | Create projects, validate/import `tasks.json`, trigger dry-runs & live runs, toggle project pause, kill own runs |
| `REVIEWER` | `reviewer` | `reviewer123` | Inspect runs, diffs, test logs, SSE streams, and approve/reject Draft PRs |
| `ADMIN` | `admin` | `admin123` | Full access including user role management and global emergency kill switch |

---

## Database Configuration

- **Default (Zero-Setup H2 in PostgreSQL Mode)**: Configured in `backend/src/main/resources/application.yml`. Flyway automatically executes `database/migrations/V1__init_schema.sql` and `V2__seed_demo_data.sql`. H2 Console is available at `http://localhost:8080/h2-console`.
- **PostgreSQL Profile**:
  1. Provision database and user using `database/scripts/init-postgres.sql`:
     ```bash
     psql -U postgres -f database/scripts/init-postgres.sql
     ```
  2. Run with the `postgres` Spring profile:
     ```bash
     cd backend
     mvn spring-boot:run -Dspring-boot.run.profiles=postgres
     ```
  3. Override connection variables if needed: `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`.

---

## API Reference

### Authentication (`/api/auth`, `/api/admin/users`)
- `POST /api/auth/login` — Authenticate with `{ "username", "password" }` and receive JWT
- `POST /api/auth/register` — Register `OWNER` or `REVIEWER` account
- `GET /api/auth/me` — Current authenticated user profile
- `GET /api/admin/users` (`ADMIN`) — List all users
- `PATCH /api/admin/users/{id}/role` (`ADMIN`) — Update a user's role

### Projects & Tasks (`/api/projects`)
- `GET /api/projects` — List projects
- `POST /api/projects` (`OWNER`, `ADMIN`) — Register a project with patch & timeout bounds
- `POST /api/projects/{id}/tasks/validate` (`OWNER`, `ADMIN`) — Validate `tasks.json` & preview priority/prerequisite order
- `POST /api/projects/{id}/tasks/import` (`OWNER`, `ADMIN`) — Validate and persist `tasks.json`
- `GET /api/projects/{id}/tasks` — List project tasks
- `GET /api/projects/{id}/tasks/ordered` — Topological + priority execution order

### Runs, SSE Events & Approvals (`/api/projects/{id}/runs`, `/api/runs/{id}`)
- `POST /api/projects/{id}/runs` (`OWNER`, `ADMIN`) — Trigger a run (`{ "taskKey", "dryRun", "force", "allowOutOfOrder" }`)
- `GET /api/projects/{id}/runs` / `GET /api/runs` — Run history
- `GET /api/runs/{id}` — Full run details, patch metrics, unified diff, test logs, approvals
- `GET /api/runs/{id}/events` — Live Server-Sent Events (`text/event-stream`; supports `?token=<jwt>` for browser `EventSource`)
- `POST /api/runs/{id}/approve` (`REVIEWER`, `ADMIN`) — Approve changes and create a **Draft PR**
- `POST /api/runs/{id}/reject` (`REVIEWER`, `ADMIN`) — Reject changes without pushing

### Kill Switch (`/api/kill-switch`, `/api/admin/kill-switch`)
- `GET /api/kill-switch` — Check global kill switch state
- `POST /api/admin/kill-switch/activate` (`ADMIN`) — Halt all new runs and terminate active subprocesses
- `POST /api/admin/kill-switch/deactivate` (`ADMIN`) — Resume normal execution
- `POST /api/projects/{id}/kill-switch?active=true|false` (`OWNER`, `ADMIN`) — Pause/resume a specific project
- `POST /api/runs/{id}/kill` (`OWNER`, `ADMIN`) — Kill a single active run

---

## Team Collaboration (4-Member Git Workflow)

Each component lives strictly inside its assigned top-level folder so all four team members can work independently on separate branches and merge cleanly without root-level conflicts:

| Team Member | Assigned Folder | Suggested Branch | Responsibility |
|---|---|---|---|
| Member 1 | `frontend/` | `feature/frontend` | Dashboard UI, SSE console, unified diff viewer, auth flow |
| Member 2 | `backend/` | `feature/backend` | Spring Boot orchestrator, schema validation, planner, Maven runner, GitHub PR API |
| Member 3 | `database/` | `feature/database` | Flyway SQL migrations, schema definitions, Postgres scripts, seed data |
| Member 4 | `authentication/` | `feature/authentication` | Spring Security filter chain, JWT service, RBAC roles, user endpoints |

After merging all four branches into `main`, `cd backend && mvn spring-boot:run` compiles and launches the fully integrated system.
