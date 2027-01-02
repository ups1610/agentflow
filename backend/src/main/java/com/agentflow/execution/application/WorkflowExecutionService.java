package com.agentflow.execution.application;

import com.agentflow.execution.api.StepExecutionResponse;
import com.agentflow.execution.api.WorkflowExecutionResponse;
import com.agentflow.execution.domain.ExecutionStatus;
import com.agentflow.execution.domain.StepExecutionStatus;
import com.agentflow.execution.domain.WorkflowExecution;
import com.agentflow.execution.infrastructure.StepExecutionRepository;
import com.agentflow.execution.infrastructure.WorkflowExecutionRepository;
import com.agentflow.workflow.application.WorkflowNotFoundException;
import com.agentflow.workflow.infrastructure.WorkflowRepository;
import java.time.Instant;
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

    public WorkflowExecutionService(WorkflowRepository workflowRepository, WorkflowExecutionRepository executionRepository,
            StepExecutionRepository stepExecutionRepository, WorkflowExecutionWorker executionWorker) {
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
    public synchronized WorkflowExecutionResponse execute(UUID workflowId, String key) {
        workflowRepository.findById(workflowId).orElseThrow(() -> new WorkflowNotFoundException(workflowId));
        if (key != null) {
            WorkflowExecution existing = executionRepository.findByIdempotencyKey(key).orElse(null);
            if (existing != null) {
                if (!existing.getWorkflowId().equals(workflowId)) {
                    throw new IdempotencyKeyConflictException(
                            "Idempotency-Key has already been used for a different workflow.");
                }
                return toResponse(existing);
            }
        }
        WorkflowExecution execution = executionRepository.save(new WorkflowExecution(workflowId, key));
        UUID id = execution.getId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                executionWorker.executeAsync(id);
            }
        });
        return toResponse(execution);
    }

    @Transactional
    public WorkflowExecutionResponse cancel(UUID id) {
        if (!executionRepository.existsById(id)) {
            throw new ExecutionNotFoundException(id);
        }

        int cancelled = executionRepository.cancelIfActive(id,
                List.of(ExecutionStatus.PENDING, ExecutionStatus.RUNNING),
                ExecutionStatus.CANCELLED, "Execution cancelled by request.", Instant.now());

        if (cancelled == 1) {
            // Persist the cancellation state before interrupting worker threads. Otherwise a
            // worker can observe the interruption while this transaction is still uncommitted,
            // read RUNNING, and incorrectly persist its attempt as FAILED.
            stepExecutionRepository.findByExecutionIdAndStatus(id, StepExecutionStatus.RUNNING)
                    .forEach(step -> {
                        step.cancel("Execution cancelled by request.");
                        stepExecutionRepository.save(step);
                    });
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    executionWorker.cancelActiveTask(id);
                }
            });
        }

        WorkflowExecution current = executionRepository.findById(id)
                .orElseThrow(() -> new ExecutionNotFoundException(id));
        return toResponse(current);
    }

    @Transactional(readOnly = true)
    public WorkflowExecutionResponse findById(UUID id) {
        return executionRepository.findById(id).map(this::toResponse)
                .orElseThrow(() -> new ExecutionNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public List<WorkflowExecutionResponse> findByWorkflowId(UUID id) {
        workflowRepository.findById(id).orElseThrow(() -> new WorkflowNotFoundException(id));
        return executionRepository.findByWorkflowIdOrderByCreatedAtDesc(id).stream().map(this::toResponse).toList();
    }

    private WorkflowExecutionResponse toResponse(WorkflowExecution e) {
        List<StepExecutionResponse> steps = stepExecutionRepository
                .findByExecutionIdOrderByPositionAscAttemptNumberAsc(e.getId()).stream()
                .map(s -> new StepExecutionResponse(s.getId(), s.getExecutionId(), s.getWorkflowStepId(),
                        s.getStepName(), s.getStepType(), s.getPosition(), s.getStatus(), s.getOutput(),
                        s.getErrorMessage(), s.getCreatedAt(), s.getStartedAt(), s.getCompletedAt(),
                        s.getAttemptNumber()))
                .toList();
        return new WorkflowExecutionResponse(e.getId(), e.getWorkflowId(), e.getStatus(), e.getCreatedAt(),
                e.getStartedAt(), e.getCompletedAt(), e.getErrorMessage(), steps);
    }
}
