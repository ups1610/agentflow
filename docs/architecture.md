# AgentFlow Architecture

## 1. Purpose and scope

AgentFlow is intended to be a practical playground for defining, running, and observing AI-agent workflows. The initial architecture prioritizes a small end-to-end workflow over premature distribution into microservices.

### Initial functional requirements

1. Create, update, retrieve, and list workflow definitions.
2. Validate a workflow and execute it as a run.
3. Inspect run status and step-level results, including failures.

### Initial non-functional requirements

1. **Reliability:** validate definitions before execution and make failure states explicit.
2. **Extensibility:** model providers and tools must be replaceable through interfaces.
3. **Observability:** capture run and step status, timestamps, duration, and sanitized error details.

### Out of scope for the first milestone

- Multi-tenant billing and usage metering.
- Distributed workflow execution across multiple services.
- A marketplace for third-party tools.
- Human approval steps and complex scheduling.
- Production-grade secrets management and enterprise access control.

## 2. High-level architecture

```mermaid
flowchart LR
    CLIENT[React + TypeScript UI] --> API[Spring Boot REST API]
    API --> APP[Application / Workflow Orchestration]
    APP --> DB[(PostgreSQL)]
    APP --> ADAPTERS[Model and Tool Adapters]
```

Start with a modular monolith. The API, domain model, and orchestration engine can be deployed together while keeping clear module boundaries. Split components only when scale or ownership makes it necessary.

## 3. Component responsibilities

### Web application

- Create and edit workflow definitions.
- Display workflow structure and validation feedback.
- Start workflow runs.
- Show run history and step-level execution details.

### REST API

- Enforce request validation and expose stable resource contracts.
- Delegate business operations to application services.
- Map domain outcomes and errors to HTTP responses.
- Avoid embedding orchestration logic in controllers.

### Application and orchestration layer

- Coordinate workflow validation and execution.
- Resolve step dependencies and determine execution order.
- Track run and step lifecycle transitions.
- Apply timeout and retry policies where configured.
- Call model and tool adapters through interfaces.

### Domain layer

Core concepts:

- **Workflow:** a versioned definition of a task.
- **WorkflowStep:** one unit of work in a workflow.
- **WorkflowRun:** one execution of a workflow version.
- **StepRun:** the execution record for an individual step.
- **ToolDefinition:** metadata and contract for a callable tool.

Keep these concepts independent of Spring, database entities, and provider SDKs.

### Persistence

PostgreSQL stores workflow definitions and execution metadata. Large outputs should not be stored without limits; define payload-size and retention policies before adding production workloads.

### Model and tool adapters

Adapters translate internal contracts into provider-specific calls. The orchestration engine should not depend directly on a particular LLM SDK or tool implementation.

## 4. Initial execution lifecycle

1. The client submits a workflow run request.
2. The API loads the requested workflow version.
3. The application layer validates the definition and creates a run record.
4. The orchestrator resolves runnable steps and invokes the relevant adapter.
5. Each step transitions through explicit states and persists its result or sanitized failure.
6. The workflow run becomes completed or failed when execution ends.
7. The client retrieves the run and its step details.

Initial lifecycle states:

- Workflow run: QUEUED, RUNNING, COMPLETED, FAILED, CANCELLED.
- Step run: PENDING, RUNNING, SUCCEEDED, FAILED, SKIPPED.

State transitions must be validated in the domain/application layer rather than accepted as arbitrary client updates.

## 5. API direction

Initial REST resource shape (subject to refinement during implementation):

| Method | Endpoint | Purpose |
|---|---|---|
| POST | /api/v1/workflows | Create a workflow |
| GET | /api/v1/workflows | List workflows |
| GET | /api/v1/workflows/{workflowId} | Get workflow details |
| PUT | /api/v1/workflows/{workflowId} | Update a workflow |
| POST | /api/v1/workflows/{workflowId}/runs | Start a run |
| GET | /api/v1/runs/{runId} | Get run and step status |

Use request/response DTOs rather than exposing persistence entities. Add pagination to list endpoints and a consistent error response format.

## 6. Backend package direction

```text
backend/
└── src/
    ├── main/java/.../agentflow/
    │   ├── workflow/
    │   │   ├── api/
    │   │   ├── application/
    │   │   ├── domain/
    │   │   └── infrastructure/
    │   ├── execution/
    │   │   ├── api/
    │   │   ├── application/
    │   │   ├── domain/
    │   │   └── infrastructure/
    │   ├── tool/
    │   │   ├── application/
    │   │   ├── domain/
    │   │   └── adapter/
    │   └── shared/
    └── test/
```

This is a package-boundary proposal, not a requirement to create every package before it has code.

## 7. Frontend direction

Organize the React application by feature rather than by generic component type:

```text
frontend/src/
├── app/              # App bootstrap, routing, providers
├── features/
│   ├── workflows/    # Workflow list, editor, API hooks
│   └── runs/         # Run history and execution details
├── components/       # Shared UI components
├── lib/              # API client and shared utilities
└── types/            # Shared frontend contracts
```

Keep API calls in feature-level service modules and represent server state explicitly. The first UI can use a simple form/list experience; a visual graph editor can follow after the execution contract is stable.

## 8. Reliability and security considerations

- Enforce maximum workflow size, step count, and input/output payload size.
- Apply bounded timeouts to model and tool calls.
- Retry only operations that are safe to retry; use idempotency keys for externally visible side effects.
- Do not log API keys, access tokens, or unredacted sensitive tool payloads.
- Treat tool outputs as untrusted input and validate them before downstream use.
- Keep provider credentials outside source control.
- Add authorization before exposing the service to multiple users.

## 9. Incremental evolution

1. Add the backend and frontend skeletons with health checks and a working local development loop.
2. Implement workflow CRUD and validation.
3. Implement sequential execution with persisted run and step states.
4. Add a first mock tool adapter and deterministic integration tests.
5. Add a real model-provider adapter behind the same interface.
6. Add asynchronous execution, cancellation, and bounded retries.
7. Add the visual workflow editor and execution timeline.

Only introduce a message broker, distributed workers, or additional services when a concrete workload requires them.

## 10. Open design decisions

- Whether workflows are strictly sequential in the first executable milestone or support a DAG immediately.
- How workflow versions are created and referenced by runs.
- Whether run execution is synchronous initially or queued from the first release.
- Which model provider and first tool adapter to implement.

These decisions should be made alongside the first vertical slice and its tests.


## 11. Implemented workflow-definition API

The first backend vertical slice now includes a persisted workflow-definition model and REST endpoints.

### Domain model

- `Workflow` owns its identity, name, description, draft status, timestamps, and ordered steps.
- `WorkflowStep` stores its name, type, description, position, and optional configuration JSON.
- A workflow owns its steps with cascade persistence and orphan removal.

### API contract

| Method | Endpoint | Result |
|---|---|---|
| POST | `/api/v1/workflows` | Creates a workflow and returns 201 with its resource URL |
| GET | `/api/v1/workflows` | Lists workflows, newest update first |
| GET | `/api/v1/workflows/{workflowId}` | Returns a workflow with ordered steps |
| PUT | `/api/v1/workflows/{workflowId}` | Replaces workflow details and its step list |
| DELETE | `/api/v1/workflows/{workflowId}` | Deletes a workflow and its steps |

Request validation is applied at the API boundary. Missing workflow IDs return a structured 404 Problem Detail response; invalid request fields return 400 with field-level errors.

### Persistence decision

The current local development configuration uses an H2 file database so the API can be started without installing PostgreSQL. The persistence layer uses Spring Data JPA; PostgreSQL can be introduced as the deployment database in a later milestone. The H2 console is enabled for local development only and must be disabled in a production profile.

### Current limitations

- Workflow steps are stored in a linear position order; dependency edges and DAG validation are not implemented yet.
- Step configuration is stored as a bounded JSON string; schema validation will be introduced with typed step definitions.
- Workflow execution and model/tool invocation are not implemented yet.
- The API currently has no authentication or multi-user ownership model.
