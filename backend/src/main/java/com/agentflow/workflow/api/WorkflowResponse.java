package com.agentflow.workflow.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record WorkflowResponse(
        UUID id,
        String name,
        String description,
        String status,
        Instant createdAt,
        Instant updatedAt,
        List<WorkflowStepResponse> steps
) {
}
