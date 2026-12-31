package com.agentflow.execution.application;

import com.agentflow.execution.domain.StepExecution;
import com.agentflow.execution.domain.WorkflowExecution;
import com.agentflow.execution.infrastructure.StepExecutionRepository;
import com.agentflow.execution.infrastructure.WorkflowExecutionRepository;
import com.agentflow.workflow.domain.Workflow;
import com.agentflow.workflow.domain.WorkflowStep;
import com.agentflow.workflow.infrastructure.WorkflowRepository;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class WorkflowExecutionWorker {
    private final WorkflowRepository workflowRepository;
    private final WorkflowExecutionRepository executionRepository;
    private final StepExecutionRepository stepExecutionRepository;
    private final List<StepExecutor> stepExecutors;
    private final TransactionTemplate transactions;

    public WorkflowExecutionWorker(WorkflowRepository workflowRepository,
            WorkflowExecutionRepository executionRepository,
            StepExecutionRepository stepExecutionRepository,
            List<StepExecutor> stepExecutors,
            PlatformTransactionManager transactionManager) {
        this.workflowRepository = workflowRepository;
        this.executionRepository = executionRepository;
        this.stepExecutionRepository = stepExecutionRepository;
        this.stepExecutors = stepExecutors;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Async("workflowExecutor")
    public void executeAsync(UUID executionId) {
        try {
            List<StepDefinition> steps = transactions.execute(status -> {
                WorkflowExecution execution = executionRepository.findById(executionId).orElseThrow();
                Workflow workflow = workflowRepository.findById(execution.getWorkflowId()).orElseThrow();
                execution.start();
                executionRepository.save(execution);
                return workflow.getSteps().stream()
                        .sorted(Comparator.comparing(WorkflowStep::getPosition))
                        .map(step -> new StepDefinition(step.getId(), step.getName(), step.getType(),
                                step.getDescription(), step.getPosition(), step.getConfigurationJson()))
                        .toList();
            });

            for (StepDefinition definition : steps) {
                StepExecution step = transactions.execute(status -> {
                    StepExecution created = stepExecutionRepository.save(new StepExecution(
                            executionId, definition.id(), definition.name(), definition.type(), definition.position()));
                    created.start();
                    return stepExecutionRepository.save(created);
                });
                try {
                    WorkflowStep snapshot = new WorkflowStep(definition.name(), definition.type(),
                            definition.description(), definition.position(), definition.configurationJson());
                    StepExecutor executor = stepExecutors.stream()
                            .filter(candidate -> candidate.supports(definition.type()))
                            .findFirst()
                            .orElseThrow(() -> new IllegalArgumentException(
                                    "No executor registered for step type: " + definition.type()));
                    String output = executor.execute(snapshot);
                    transactions.executeWithoutResult(status -> {
                        StepExecution current = stepExecutionRepository.findById(step.getId()).orElseThrow();
                        current.succeed(output);
                        stepExecutionRepository.save(current);
                    });
                } catch (RuntimeException exception) {
                    String message = exception.getMessage() == null ? "Step execution failed" : exception.getMessage();
                    transactions.executeWithoutResult(status -> {
                        StepExecution current = stepExecutionRepository.findById(step.getId()).orElseThrow();
                        current.fail(message);
                        stepExecutionRepository.save(current);
                        WorkflowExecution execution = executionRepository.findById(executionId).orElseThrow();
                        execution.fail("Step '" + definition.name() + "' failed: " + message);
                        executionRepository.save(execution);
                    });
                    return;
                }
            }
            transactions.executeWithoutResult(status -> {
                WorkflowExecution execution = executionRepository.findById(executionId).orElseThrow();
                execution.complete();
                executionRepository.save(execution);
            });
        } catch (RuntimeException exception) {
            transactions.executeWithoutResult(status -> {
                WorkflowExecution execution = executionRepository.findById(executionId).orElseThrow();
                execution.fail(exception.getMessage() == null ? "Workflow execution failed" : exception.getMessage());
                executionRepository.save(execution);
            });
        }
    }

    private record StepDefinition(Long id, String name, String type, String description,
            Integer position, String configurationJson) {}
}
