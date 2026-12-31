package com.agentflow.execution.api;

import com.agentflow.execution.domain.StepExecutionStatus;
import java.time.Instant;
import java.util.UUID;

public record StepExecutionResponse(
        Long id,
        UUID executionId,
        Long workflowStepId,
        String stepName,
        String stepType,
        Integer position,
        StepExecutionStatus status,
        String output,
        String errorMessage,
        Instant createdAt,
        Instant startedAt,
        Instant completedAt
) {
}
