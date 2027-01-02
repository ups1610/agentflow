package com.agentflow.execution.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "step_executions")
public class StepExecution {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private UUID executionId;
    private Long workflowStepId;
    @Column(nullable = false, length = 80) private String stepName;
    @Column(nullable = false, length = 40) private String stepType;
    @Column(nullable = false) private Integer position;
    @Column(nullable = false) private Integer attemptNumber;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private StepExecutionStatus status;
    @Column(length = 4000) private String output;
    @Column(length = 2000) private String errorMessage;
    @Column(nullable = false) private Instant createdAt;
    private Instant startedAt;
    private Instant completedAt;

    protected StepExecution() {}

    public StepExecution(UUID executionId, Long workflowStepId, String stepName, String stepType, Integer position) {
        this(executionId, workflowStepId, stepName, stepType, position, 1);
    }

    public StepExecution(UUID executionId, Long workflowStepId, String stepName, String stepType,
            Integer position, Integer attemptNumber) {
        this.executionId = executionId;
        this.workflowStepId = workflowStepId;
        this.stepName = stepName;
        this.stepType = stepType;
        this.position = position;
        this.attemptNumber = attemptNumber;
        this.status = StepExecutionStatus.PENDING;
        this.createdAt = Instant.now();
    }

    public void start() {
        if (status == StepExecutionStatus.PENDING) {
            status = StepExecutionStatus.RUNNING;
            startedAt = Instant.now();
        }
    }

    public void succeed(String result) {
        if (status == StepExecutionStatus.RUNNING) {
            status = StepExecutionStatus.SUCCEEDED;
            output = result;
            completedAt = Instant.now();
        }
    }

    public void fail(String message) {
        if (status == StepExecutionStatus.RUNNING) {
            status = StepExecutionStatus.FAILED;
            errorMessage = message;
            completedAt = Instant.now();
        }
    }

    public void skip(String message) {
        if (status == StepExecutionStatus.PENDING) {
            status = StepExecutionStatus.SKIPPED;
            errorMessage = message;
            completedAt = Instant.now();
        }
    }

    public void cancel(String message) {
        if (status == StepExecutionStatus.PENDING || status == StepExecutionStatus.RUNNING) {
            status = StepExecutionStatus.CANCELLED;
            errorMessage = message;
            completedAt = Instant.now();
        }
    }

    public Long getId() { return id; }
    public UUID getExecutionId() { return executionId; }
    public Long getWorkflowStepId() { return workflowStepId; }
    public String getStepName() { return stepName; }
    public String getStepType() { return stepType; }
    public Integer getPosition() { return position; }
    public Integer getAttemptNumber() { return attemptNumber; }
    public StepExecutionStatus getStatus() { return status; }
    public String getOutput() { return output; }
    public String getErrorMessage() { return errorMessage; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
}
