# AgentFlow

**An AI agent workflow and orchestration playground.**

AgentFlow is an evolving platform for designing, executing, and observing tool-using AI agent workflows. It aims to make agent behavior explicit: define steps, connect tools, manage execution state, and inspect what happened.

> Status: workflow CRUD, a connected workflow studio UI, and persisted execution lifecycle APIs are implemented. Sequential background step execution, persisted per-step results, live execution polling, and startup recovery for interrupted runs are implemented using the initial MOCK executor.

## Why AgentFlow?

Agent prototypes become difficult to reason about when prompts, tools, state, and control flow are tightly coupled. AgentFlow explores a structured approach:

- **Explicit workflows** — represent an agent task as a sequence or graph of steps.
- **Tool integration** — expose capabilities through well-defined tool contracts.
- **Observable execution** — capture step status, inputs/outputs, errors, and timing.
- **Reliable orchestration** — handle retries, timeouts, and execution state deliberately.
- **Provider flexibility** — keep model-provider integration behind replaceable interfaces.

## Current capabilities

- Create, list, and delete workflow definitions from the React workflow studio.
- Persist ordered workflow steps.
- Trigger an execution and inspect its lifecycle record and history.
- Use the local Spring Boot API from the Vite development server (CORS enabled for `http://localhost:5173`).

Executions run asynchronously. The API returns a `PENDING` execution immediately, then the worker persists workflow and step-level state as work progresses. The initial `MOCK` executor is available for end-to-end testing; LLM and external tool execution are not wired yet.\n\nTransient step failures can be retried when an executor throws `RetryableStepException`. Every attempt is stored as a separate step-execution record with its attempt number, timestamps, output, and error. Defaults are three attempts, a 30-second step timeout, a 300-second workflow timeout, and exponential backoff starting at 250 ms (capped at 5 seconds). Override these under `agentflow.execution` in `application.yml`. Timeouts interrupt the worker task, but an executor that ignores thread interruption may continue running; external side effects must still be idempotent.\n\nCancel a pending or running execution with `POST /api/v1/executions/{executionId}/cancel`. Cancellation is persisted and prevents subsequent steps from starting. An already-running external operation is interrupted best-effort, so executor implementations should honor interruption and use downstream idempotency.

Execution requests also accept an optional `Idempotency-Key` header (up to 128 characters). Reusing the same key for the same workflow returns the original execution instead of creating another run; reusing it for a different workflow returns HTTP 409. Keys are stored with a unique database constraint. The in-process request path serializes key checks; a multi-instance deployment should move this coordination to a shared database-backed atomic claim before being considered fully race-safe.

On application startup, AgentFlow resumes persisted `PENDING` executions. Persisted `RUNNING` executions are marked `FAILED` (including any running step) with an interruption message. They are deliberately not replayed automatically because a step may have completed an external side effect before the process stopped. This avoids silently duplicating side effects; safe retries and idempotency are a future milestone.

## Planned capabilities

1. Create and manage workflows.
2. Define workflow steps and connect them into an execution graph.
3. Configure model and tool-backed steps.
4. Execute a workflow and inspect its run history.
5. View step-level status, outputs, errors, and execution duration.

The first milestone will focus on a small, working vertical slice rather than a large feature set.

## Technology

| Area | Technology |
|---|---|
| Backend | Java 21, Spring Boot |
| Frontend | React 19, TypeScript, Vite |
| API | REST |
| Local persistence | H2 file database (development) |
| Production persistence | PostgreSQL (planned) |
| Testing | JUnit 5; frontend test tooling to follow |
| Local development | Maven and npm |

## High-level architecture

```mermaid
flowchart LR
    UI[React Web App] --> API[Spring Boot API]
    API --> CORE[Workflow Orchestrator]
    CORE --> TOOLS[Tool / Model Adapters]
    CORE --> DB[(PostgreSQL)]
```

See [Architecture](docs/architecture.md) for component responsibilities, the initial execution lifecycle, and planned evolution.

## Repository structure

```text
agentflow/
├── backend/                 # Spring Boot API
├── frontend/                # React + TypeScript application
├── docs/
│   └── architecture.md      # Architecture and design decisions
├── .editorconfig
├── .gitignore
└── README.md
```

## Getting started

### Prerequisites

- Java 21
- Maven 3.9+ (or use a Maven wrapper when added)
- Node.js 20.19+ or 22.12+
- npm

### Run the backend

```bash
cd backend
mvn spring-boot:run
```

The Spring Boot application starts on http://localhost:8080. Check its health at http://localhost:8080/actuator/health. Workflow definitions are stored in a local H2 file database; the H2 console is available at http://localhost:8080/h2-console during development.

### Run with PostgreSQL (optional)

The default local profile uses the H2 file database. To run against PostgreSQL instead, start the database:

```bash
docker compose up -d postgres
```

Then start the backend with the PostgreSQL profile:

```bash
cd backend
SPRING_PROFILES_ACTIVE=postgres mvn spring-boot:run
```

On Windows PowerShell, use `$env:SPRING_PROFILES_ACTIVE="postgres"` before running Maven.
The PostgreSQL profile reads `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`; defaults match the local Compose service. Stop the database with `docker compose down`. Add `-v` only when you intentionally want to delete its persisted volume.

### PostgreSQL integration tests

The PostgreSQL integration test runs when `AGENTFLOW_TEST_DB_URL`, `AGENTFLOW_TEST_DB_USERNAME`, and `AGENTFLOW_TEST_DB_PASSWORD` are set. GitHub Actions supplies a PostgreSQL 16 service container, so CI executes this test rather than silently skipping it.

For a local run, start the Compose database and configure the test connection:

```bash
docker compose up -d postgres
cd backend
```

On macOS/Linux:

```bash
export AGENTFLOW_TEST_DB_URL=jdbc:postgresql://localhost:5432/agentflow
export AGENTFLOW_TEST_DB_USERNAME=agentflow
export AGENTFLOW_TEST_DB_PASSWORD=agentflow
mvn test
```

On Windows PowerShell:

```powershell
$env:AGENTFLOW_TEST_DB_URL="jdbc:postgresql://localhost:5432/agentflow"
$env:AGENTFLOW_TEST_DB_USERNAME="agentflow"
$env:AGENTFLOW_TEST_DB_PASSWORD="agentflow"
mvn test
```

Without these test database variables, the PostgreSQL integration test is skipped; the regular H2-backed unit and application tests still run.

### Run the frontend

In a second terminal:

```bash
cd frontend
npm install
npm run dev
```

Open the Vite URL printed in the terminal (normally http://localhost:5173).

### Build checks

```bash
# Backend tests
cd backend && mvn test

# Frontend type-check and production build
cd frontend && npm run build
```

## Workflow API

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/v1/workflows` | Create a workflow with ordered steps |
| GET | `/api/v1/workflows` | List workflows |
| GET | `/api/v1/workflows/{workflowId}` | Retrieve a workflow and its steps |
| PUT | `/api/v1/workflows/{workflowId}` | Replace workflow details and steps |
| DELETE | `/api/v1/workflows/{workflowId}` | Delete a workflow |
| POST | `/api/v1/workflows/{workflowId}/executions` | Queue an asynchronous workflow execution |
| GET | `/api/v1/executions/{executionId}` | Retrieve an execution record |\n| POST | `/api/v1/executions/{executionId}/cancel` | Cancel a pending or running execution |
| GET | `/api/v1/workflows/{workflowId}/executions` | List workflow execution records |

Workflow requests validate required names, step names/types, field lengths, and non-negative step positions. Missing workflows return a structured 404 response.

## Try a sample workflow

Start the backend and frontend using the commands above. You can create a two-step workflow directly through the API (or use the Workflow Studio UI).

Create a workflow:

```bash
curl -X POST http://localhost:8080/api/v1/workflows \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Customer onboarding demo",
    "description": "A simple two-step workflow to verify background execution.",
    "steps": [
      {
        "name": "Validate customer profile",
        "type": "MOCK",
        "description": "Simulate checking required customer details.",
        "position": 0,
        "configurationJson": "{\\"check\\":\\"profile\\",\\"requiredFields\\":[\\"name\\",\\"email\\"]}"
      },
      {
        "name": "Prepare welcome message",
        "type": "MOCK",
        "description": "Simulate preparing a welcome message after validation.",
        "position": 1,
        "configurationJson": "{\\"template\\":\\"welcome-v1\\",\\"channel\\":\\"email\\"}"
      }
    ]
  }'
```

Copy the workflow `id` from the response, then queue an execution:

```bash
curl -X POST http://localhost:8080/api/v1/workflows/<WORKFLOW_ID>/executions
```

The response includes an execution `id` and normally starts at `PENDING`. Poll its status (or watch the Workflow Studio UI):

```bash
curl http://localhost:8080/api/v1/executions/<EXECUTION_ID>
```

You can safely retry the create-execution HTTP request using the same idempotency key:

```bash
curl -X POST http://localhost:8080/api/v1/workflows/<WORKFLOW_ID>/executions \
  -H "Idempotency-Key: customer-onboarding-request-001"
```

Sending this command repeatedly with the same key and workflow returns the same execution ID. The key is scoped globally: using it with a different workflow returns HTTP 409. Omit the header when you intentionally want a new execution.
For the sample above, expect the execution to reach `COMPLETED` and both steps to reach `SUCCEEDED`. Each mock step returns an output containing `executed successfully`. The mock executor simulates the step; it does not send email or validate a real customer.

## Engineering principles

- Keep domain logic independent from framework and provider details.
- Prefer small interfaces and explicit contracts over hidden coupling.
- Validate workflow definitions before execution.
- Make retries safe and side effects explicit.
- Test orchestration behavior, failure paths, and API contracts.
- Document meaningful architectural decisions.

## Roadmap

- [x] Create repository and initial project direction.
- [x] Document the initial architecture.
- [x] Add backend and frontend application skeletons.
- [x] Define initial workflow and workflow-step domain models.
- [x] Implement workflow CRUD APIs and local persistence.
- [x] Add a workflow studio UI connected to workflow and execution APIs.
- [x] Persist workflow execution lifecycle records.
- [x] Implement sequential step execution with executor strategies and step-level results.
- [x] Run workflow execution in the background and poll active executions from the UI.
- [x] Recover pending executions on startup and safely fail interrupted running executions.
- [x] Add idempotency-key support to prevent duplicate execution creation on retried requests.\n- [x] Add retryable-step contract, bounded retries, exponential backoff, step/workflow timeouts, cancellation, and per-attempt execution history.
- [x] Add workflow step editing and richer run inspection.
- [x] Add PostgreSQL configuration, integration tests, and local Docker setup.

## Contributing

This project is under active development. Issues and pull requests are welcome. For substantial changes, open an issue first to discuss the proposed design.

## License

Distributed under the MIT License. See [LICENSE](LICENSE).
