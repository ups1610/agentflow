package com.agentflow.execution.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "workflow_executions")
public class WorkflowExecution {
    @Id private UUID id;
    @Column(nullable = false) private UUID workflowId;
    @Column(name = "idempotency_key", unique = true, length = 128) private String idempotencyKey;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private ExecutionStatus status;
    @Column(nullable = false) private Instant createdAt;
    private Instant startedAt;
    private Instant completedAt;
    @Column(length = 2000) private String errorMessage;
    protected WorkflowExecution() {}
    public WorkflowExecution(UUID workflowId) { this(workflowId, null); }
    public WorkflowExecution(UUID workflowId, String idempotencyKey) {
        this.id = UUID.randomUUID(); this.workflowId = workflowId; this.idempotencyKey = idempotencyKey;
        this.status = ExecutionStatus.PENDING; this.createdAt = Instant.now();
    }
    public void start() { if (status == ExecutionStatus.PENDING) { status = ExecutionStatus.RUNNING; startedAt = Instant.now(); } }
    public void complete() { if (status == ExecutionStatus.RUNNING) { status = ExecutionStatus.COMPLETED; completedAt = Instant.now(); } }
    public void fail(String message) { if (status != ExecutionStatus.CANCELLED) { status = ExecutionStatus.FAILED; errorMessage = message; completedAt = Instant.now(); } }
    public void cancel() { if (status == ExecutionStatus.PENDING || status == ExecutionStatus.RUNNING) { status = ExecutionStatus.CANCELLED; errorMessage = "Execution cancelled by request."; completedAt = Instant.now(); } }
    public UUID getId() { return id; }
    public UUID getWorkflowId() { return workflowId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public ExecutionStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public String getErrorMessage() { return errorMessage; }
}
