package com.agentflow.execution.application;

import com.agentflow.workflow.domain.WorkflowStep;

public interface StepExecutor {
    boolean supports(String stepType);
    String execute(WorkflowStep step);
}
