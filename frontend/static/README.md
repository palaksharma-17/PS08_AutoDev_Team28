# Frontend Component (`frontend/`)

Owned by the **Frontend Team Member**.

## Contents
- `static/index.html`: Single-page AutoDev dashboard UI (auth view, projects/guardrails, `tasks.json` validator, priority/prerequisite queue, live SSE inspector, colorized unified diff viewer, manual approval bar, kill switch controls, and run history).
- `static/css/styles.css`: Dark developer-tool theme and diff styling.
- `static/js/api.js`: Stateless JWT API client.
- `static/js/sse.js`: Live Server-Sent Events (`EventSource`) subscriber for `/api/runs/{id}/events`.
- `static/js/app.js`: Interactive dashboard controller and RBAC view toggling.

## Integration
`backend/pom.xml` maps `../frontend/static` onto the Spring Boot classpath under `static/`, serving the UI automatically at `http://localhost:8080/`.
