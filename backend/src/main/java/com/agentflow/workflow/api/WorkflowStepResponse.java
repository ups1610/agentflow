package com.agentflow.workflow.api;

public record WorkflowStepResponse(
        Long id,
        String name,
        String type,
        String description,
        Integer position,
        String configurationJson
) {
}
