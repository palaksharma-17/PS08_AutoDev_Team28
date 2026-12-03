# Backend Component (`backend/`)

Owned by the **Backend Team Member**.

## Responsibilities
- Spring Boot 3.4.2 application entry point (`AutoDevApplication`) and configuration (`application.yml`, `application-postgres.yml`).
- Core PS08 domain entities (`Project`, `TaskItem`, `TaskRun`, `PatchRecord`, `ApprovalRecord`, `KillSwitch`).
- JSON Schema validation (`TaskSchemaValidatorService`), priority + prerequisite topological sorting (`TaskOrderingService`), and duplicate run prevention (`DuplicateRunGuardService`).
- Bounded structured patch & unified diff engine (`PatchGeneratorService`).
- Isolated workspace preparation & fixed Maven test runner with limits and kill-switch polling (`IsolatedWorkspaceRunnerService`).
- GitHub Draft PR integration (`GitHubPrService`), live SSE stream (`SseRunStreamService`), and REST APIs.
- Built-in Demo Calculator Service repository (`src/main/resources/demo-repo/`) for instant end-to-end verification.

## Build & Run
```bash
cd backend
mvn test
mvn spring-boot:run
```
