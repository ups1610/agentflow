package com.agentflow.execution.api;

import com.agentflow.execution.domain.ExecutionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record WorkflowExecutionResponse(
        UUID id,
        UUID workflowId,
        ExecutionStatus status,
        Instant createdAt,
        Instant startedAt,
        Instant completedAt,
        String errorMessage,
        List<StepExecutionResponse> steps
) {
}
