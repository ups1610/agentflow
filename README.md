# AgentFlow

**An AI agent workflow and orchestration playground.**

AgentFlow is an evolving platform for designing, executing, and observing tool-using AI agent workflows. It aims to make agent behavior explicit: define steps, connect tools, manage execution state, and inspect what happened.

> Status: early-stage foundation. This repository documents the proposed architecture and MVP direction; implementation will be added incrementally.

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

## Proposed technology

| Area | Technology |
|---|---|
| Backend | Java 21, Spring Boot |
| Frontend | React, TypeScript, Vite |
| API | REST, with OpenAPI documentation |
| Persistence | PostgreSQL |
| Cache / short-lived state | Redis (when required) |
| Testing | JUnit 5, Mockito, Vitest, React Testing Library |
| Local development | Docker Compose |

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
├── backend/                 # Spring Boot application (planned)
├── frontend/                # React + TypeScript application (planned)
├── docs/
│   └── architecture.md      # Architecture and design decisions
├── .editorconfig
├── .gitignore
└── README.md
```

## Getting started

The project scaffold is being built in milestones. Until the backend and frontend applications are added, there are no application commands to run.

Planned local workflow:

1. Install Java 21, Node.js LTS, and Docker.
2. Start supporting services with Docker Compose.
3. Run the Spring Boot backend.
4. Run the Vite frontend.

Exact commands will be added with the first executable application scaffold.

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
- [ ] Add backend and frontend application skeletons.
- [ ] Define workflow and execution domain models.
- [ ] Implement workflow CRUD APIs.
- [ ] Implement a basic workflow execution engine.
- [ ] Add a minimal workflow editor and run-inspection UI.
- [ ] Add persistence, integration tests, and local Docker setup.

## Contributing

This project is under active development. Issues and pull requests are welcome. For substantial changes, open an issue first to discuss the proposed design.

## License

Distributed under the MIT License. See [LICENSE](LICENSE).
