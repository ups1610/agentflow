# AgentFlow

**An AI agent workflow and orchestration playground.**

AgentFlow is an evolving platform for designing, executing, and observing tool-using AI agent workflows. It aims to make agent behavior explicit: define steps, connect tools, manage execution state, and inspect what happened.

> Status: first backend milestone. Workflow definition CRUD, step persistence, request validation, and API error handling are implemented.

## Why AgentFlow?

Agent prototypes become difficult to reason about when prompts, tools, state, and control flow are tightly coupled. AgentFlow explores a structured approach:

- **Explicit workflows** — represent an agent task as a sequence or graph of steps.
- **Tool integration** — expose capabilities through well-defined tool contracts.
- **Observable execution** — capture step status, inputs/outputs, errors, and timing.
- **Reliable orchestration** — handle retries, timeouts, and execution state deliberately.
- **Provider flexibility** — keep model-provider integration behind replaceable interfaces.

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

Workflow requests validate required names, step names/types, field lengths, and non-negative step positions. Missing workflows return a structured 404 response.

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
- [ ] Implement a basic workflow execution engine.
- [ ] Add a minimal workflow editor and run-inspection UI.
- [ ] Add PostgreSQL configuration, integration tests, and local Docker setup.

## Contributing

This project is under active development. Issues and pull requests are welcome. For substantial changes, open an issue first to discuss the proposed design.

## License

Distributed under the MIT License. See [LICENSE](LICENSE).
