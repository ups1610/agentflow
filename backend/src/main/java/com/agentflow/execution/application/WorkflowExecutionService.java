package com.agentflow.execution.application;

import com.agentflow.execution.api.StepExecutionResponse;
import com.agentflow.execution.api.WorkflowExecutionResponse;
import com.agentflow.execution.domain.StepExecution;
import com.agentflow.execution.domain.WorkflowExecution;
import com.agentflow.execution.infrastructure.StepExecutionRepository;
import com.agentflow.execution.infrastructure.WorkflowExecutionRepository;
import com.agentflow.workflow.application.WorkflowNotFoundException;
import com.agentflow.workflow.domain.Workflow;
import com.agentflow.workflow.domain.WorkflowStep;
import com.agentflow.workflow.infrastructure.WorkflowRepository;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkflowExecutionService {

    private final WorkflowRepository workflowRepository;
    private final WorkflowExecutionRepository executionRepository;
    private final StepExecutionRepository stepExecutionRepository;
    private final List<StepExecutor> stepExecutors;

    public WorkflowExecutionService(
            WorkflowRepository workflowRepository,
            WorkflowExecutionRepository executionRepository,
            StepExecutionRepository stepExecutionRepository,
            List<StepExecutor> stepExecutors) {
        this.workflowRepository = workflowRepository;
        this.executionRepository = executionRepository;
        this.stepExecutionRepository = stepExecutionRepository;
        this.stepExecutors = stepExecutors;
    }

    @Transactional
    public WorkflowExecutionResponse execute(UUID workflowId) {
        Workflow workflow = workflowRepository.findById(workflowId)
                .orElseThrow(() -> new WorkflowNotFoundException(workflowId));

        WorkflowExecution execution = executionRepository.save(new WorkflowExecution(workflowId));
        execution.start();
        executionRepository.save(execution);

        List<WorkflowStep> orderedSteps = workflow.getSteps().stream()
                .sorted(Comparator.comparing(WorkflowStep::getPosition))
                .toList();

        for (WorkflowStep workflowStep : orderedSteps) {
            StepExecution stepExecution = stepExecutionRepository.save(new StepExecution(
                    execution.getId(),
                    workflowStep.getId(),
                    workflowStep.getName(),
                    workflowStep.getType(),
                    workflowStep.getPosition()));
            stepExecution.start();
            stepExecutionRepository.save(stepExecution);

            try {
                StepExecutor executor = stepExecutors.stream()
                        .filter(candidate -> candidate.supports(workflowStep.getType()))
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException(
                                "No executor registered for step type: " + workflowStep.getType()));
                String output = executor.execute(workflowStep);
                stepExecution.succeed(output);
                stepExecutionRepository.save(stepExecution);
            } catch (RuntimeException exception) {
                String message = exception.getMessage() == null ? "Step execution failed" : exception.getMessage();
                stepExecution.fail(message);
                stepExecutionRepository.save(stepExecution);
                execution.fail("Step '" + workflowStep.getName() + "' failed: " + message);
                executionRepository.save(execution);
                return toResponse(execution);
            }
        }

        execution.complete();
        executionRepository.save(execution);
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
                .findByExecutionIdOrderByPositionAsc(execution.getId())
                .stream()
                .map(this::toStepResponse)
                .toList();

        return new WorkflowExecutionResponse(
                execution.getId(),
                execution.getWorkflowId(),
                execution.getStatus(),
                execution.getCreatedAt(),
                execution.getStartedAt(),
                execution.getCompletedAt(),
                execution.getErrorMessage(),
                steps);
    }

    private StepExecutionResponse toStepResponse(StepExecution step) {
        return new StepExecutionResponse(
                step.getId(),
                step.getExecutionId(),
                step.getWorkflowStepId(),
                step.getStepName(),
                step.getStepType(),
                step.getPosition(),
                step.getStatus(),
                step.getOutput(),
                step.getErrorMessage(),
                step.getCreatedAt(),
                step.getStartedAt(),
                step.getCompletedAt());
    }
}
