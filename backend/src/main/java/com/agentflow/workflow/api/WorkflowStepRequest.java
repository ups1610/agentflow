package com.agentflow.workflow.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;

public record WorkflowStepRequest(
        @NotBlank @Size(max = 80) String name,
        @NotBlank @Size(max = 40) String type,
        @Size(max = 1000) String description,
        @NotNull @PositiveOrZero Integer position,
        @Size(max = 4000) String configurationJson,
        List<@NotNull @PositiveOrZero Integer> dependsOn
) {
    public WorkflowStepRequest(String name, String type, String description, Integer position,
            String configurationJson) {
        this(name, type, description, position, configurationJson, List.of());
    }
}
