package com.agentflow.execution.application;

import com.agentflow.workflow.domain.WorkflowStep;
import org.springframework.stereotype.Component;

@Component
public class MockStepExecutor implements StepExecutor {

    @Override
    public boolean supports(String stepType) {
        return "MOCK".equalsIgnoreCase(stepType);
    }

    @Override
    public String execute(WorkflowStep step) {
        return "Mock step '" + step.getName() + "' executed successfully"
                + (step.getConfigurationJson() == null ? "" : " with configuration " + step.getConfigurationJson());
    }
}
