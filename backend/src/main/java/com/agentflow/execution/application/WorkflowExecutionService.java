package com.agentflow.execution.application;

import com.agentflow.execution.api.StepExecutionResponse;
import com.agentflow.execution.api.WorkflowExecutionResponse;
import com.agentflow.execution.domain.WorkflowExecution;
import com.agentflow.execution.infrastructure.StepExecutionRepository;
import com.agentflow.execution.infrastructure.WorkflowExecutionRepository;
import com.agentflow.workflow.application.WorkflowNotFoundException;
import com.agentflow.workflow.infrastructure.WorkflowRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class WorkflowExecutionService {
    private final WorkflowRepository workflowRepository;
    private final WorkflowExecutionRepository executionRepository;
    private final StepExecutionRepository stepExecutionRepository;
    private final WorkflowExecutionWorker executionWorker;

    public WorkflowExecutionService(WorkflowRepository workflowRepository,
            WorkflowExecutionRepository executionRepository,
            StepExecutionRepository stepExecutionRepository,
            WorkflowExecutionWorker executionWorker) {
        this.workflowRepository = workflowRepository;
        this.executionRepository = executionRepository;
        this.stepExecutionRepository = stepExecutionRepository;
        this.executionWorker = executionWorker;
    }

    @Transactional
    public WorkflowExecutionResponse execute(UUID workflowId) {
        return execute(workflowId, null);
    }

    @Transactional
    public synchronized WorkflowExecutionResponse execute(UUID workflowId, String idempotencyKey) {
        workflowRepository.findById(workflowId)
                .orElseThrow(() -> new WorkflowNotFoundException(workflowId));

        if (idempotencyKey != null) {
            WorkflowExecution existing = executionRepository.findByIdempotencyKey(idempotencyKey)
                    .orElse(null);
            if (existing != null) {
                if (!existing.getWorkflowId().equals(workflowId)) {
                    throw new IdempotencyKeyConflictException(
                            "Idempotency-Key has already been used for a different workflow.");
                }
                return toResponse(existing);
            }
        }

        WorkflowExecution execution = executionRepository.save(
                new WorkflowExecution(workflowId, idempotencyKey));
        UUID executionId = execution.getId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                executionWorker.executeAsync(executionId);
            }
        });
        return toResponse(execution);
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
        List<StepExecutionResponse> steps = stepExecutionRepository
                .findByExecutionIdOrderByPositionAsc(execution.getId()).stream()
                .map(step -> new StepExecutionResponse(step.getId(), step.getExecutionId(),
                        step.getWorkflowStepId(), step.getStepName(), step.getStepType(),
                        step.getPosition(), step.getStatus(), step.getOutput(), step.getErrorMessage(),
                        step.getCreatedAt(), step.getStartedAt(), step.getCompletedAt()))
                .toList();
        return new WorkflowExecutionResponse(execution.getId(), execution.getWorkflowId(),
                execution.getStatus(), execution.getCreatedAt(), execution.getStartedAt(),
                execution.getCompletedAt(), execution.getErrorMessage(), steps);
    }
}
