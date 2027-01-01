package com.agentflow.workflow.api;

import java.util.List;

public record WorkflowStepResponse(
        Long id,
        String name,
        String type,
        String description,
        Integer position,
        String configurationJson,
        List<Integer> dependsOn
) {
}
