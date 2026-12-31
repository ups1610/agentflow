package com.agentflow.execution.application;

import com.agentflow.execution.api.WorkflowExecutionResponse;
import com.agentflow.execution.domain.WorkflowExecution;
import com.agentflow.execution.infrastructure.WorkflowExecutionRepository;
import com.agentflow.workflow.application.WorkflowNotFoundException;
import com.agentflow.workflow.infrastructure.WorkflowRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkflowExecutionService {

    private final WorkflowRepository workflowRepository;
    private final WorkflowExecutionRepository executionRepository;

    public WorkflowExecutionService(
            WorkflowRepository workflowRepository,
            WorkflowExecutionRepository executionRepository) {
        this.workflowRepository = workflowRepository;
        this.executionRepository = executionRepository;
    }

    @Transactional
    public WorkflowExecutionResponse execute(UUID workflowId) {
        workflowRepository.findById(workflowId)
                .orElseThrow(() -> new WorkflowNotFoundException(workflowId));

        WorkflowExecution execution = executionRepository.save(new WorkflowExecution(workflowId));
        execution.start();
        executionRepository.save(execution);

        // The first milestone validates the lifecycle. Step execution strategies
        // and persisted per-step results are introduced in the next increment.
        execution.complete();
        return toResponse(executionRepository.save(execution));
    }

    @Transactional(readOnly = true)
    public WorkflowExecutionResponse findById(UUID executionId) {
        return executionRepository.findById(executionId)
                .map(this::toResponse)
                .orElseThrow(() -> new ExecutionNotFoundException(executionId));
    }

    @Transactional(readOnly = true)
    public List<WorkflowExecutionResponse> findByWorkflowId(UUID workflowId) {
        workflowRepository.findById(workflowId)
                .orElseThrow(() -> new WorkflowNotFoundException(workflowId));
        return executionRepository.findByWorkflowIdOrderByCreatedAtDesc(workflowId)
                .stream().map(this::toResponse).toList();
    }

    private WorkflowExecutionResponse toResponse(WorkflowExecution execution) {
        return new WorkflowExecutionResponse(
                execution.getId(),
                execution.getWorkflowId(),
                execution.getStatus(),
                execution.getCreatedAt(),
                execution.getStartedAt(),
                execution.getCompletedAt(),
                execution.getErrorMessage());
    }
}
