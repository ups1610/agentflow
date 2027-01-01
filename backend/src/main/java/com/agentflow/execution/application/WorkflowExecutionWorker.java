package com.agentflow.execution.application;

import com.agentflow.execution.domain.ExecutionStatus;
import com.agentflow.execution.domain.StepExecution;
import com.agentflow.execution.domain.WorkflowExecution;
import com.agentflow.execution.infrastructure.StepExecutionRepository;
import com.agentflow.execution.infrastructure.WorkflowExecutionRepository;
import com.agentflow.workflow.domain.Workflow;
import com.agentflow.workflow.domain.WorkflowStep;
import com.agentflow.workflow.infrastructure.WorkflowRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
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
    private final Executor stepExecutor;
    private final int maxAttempts;
    private final long stepTimeoutSeconds;
    private final long workflowTimeoutSeconds;
    private final long initialBackoffMillis;
    private final long maxBackoffMillis;
    private final Map<UUID, FutureTask<String>> activeTasks = new ConcurrentHashMap<>();

    public WorkflowExecutionWorker(WorkflowRepository workflowRepository,
            WorkflowExecutionRepository executionRepository, StepExecutionRepository stepExecutionRepository,
            List<StepExecutor> stepExecutors, PlatformTransactionManager transactionManager,
            @Qualifier("stepExecutor") Executor stepExecutor,
            @Value("${agentflow.execution.max-attempts:3}") int maxAttempts,
            @Value("${agentflow.execution.step-timeout-seconds:30}") long stepTimeoutSeconds,
            @Value("${agentflow.execution.workflow-timeout-seconds:300}") long workflowTimeoutSeconds,
            @Value("${agentflow.execution.initial-backoff-millis:250}") long initialBackoffMillis,
            @Value("${agentflow.execution.max-backoff-millis:5000}") long maxBackoffMillis) {
        this.workflowRepository = workflowRepository;
        this.executionRepository = executionRepository;
        this.stepExecutionRepository = stepExecutionRepository;
        this.stepExecutors = stepExecutors;
        this.transactions = new TransactionTemplate(transactionManager);
        this.stepExecutor = stepExecutor;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.stepTimeoutSeconds = Math.max(1, stepTimeoutSeconds);
        this.workflowTimeoutSeconds = Math.max(1, workflowTimeoutSeconds);
        this.initialBackoffMillis = Math.max(0, initialBackoffMillis);
        this.maxBackoffMillis = Math.max(0, maxBackoffMillis);
    }

    @Async("workflowExecutor")
    public void executeAsync(UUID executionId) {
        Instant deadline = Instant.now().plusSeconds(workflowTimeoutSeconds);
        try {
            List<StepDefinition> steps = transactions.execute(status -> {
                WorkflowExecution execution = executionRepository.findById(executionId).orElseThrow();
                if (execution.getStatus() == ExecutionStatus.CANCELLED) return List.of();
                Workflow workflow = workflowRepository.findById(execution.getWorkflowId()).orElseThrow();
                execution.start();
                executionRepository.save(execution);
                return workflow.getSteps().stream().sorted(Comparator.comparing(WorkflowStep::getPosition))
                        .map(step -> new StepDefinition(step.getId(), step.getName(), step.getType(),
                                step.getDescription(), step.getPosition(), step.getConfigurationJson())).toList();
            });

            for (StepDefinition definition : steps) {
                if (isCancelled(executionId)) return;
                if (Instant.now().isAfter(deadline)) {
                    failExecution(executionId, "Workflow timeout exceeded.");
                    return;
                }
                boolean succeeded = false;
                for (int attempt = 1; attempt <= maxAttempts && !succeeded; attempt++) {
                    final int attemptNumber = attempt;
                    if (isCancelled(executionId)) return;
                    StepExecution step = transactions.execute(status -> {
                        StepExecution created = stepExecutionRepository.save(new StepExecution(executionId,
                                definition.id(), definition.name(), definition.type(), definition.position(), attemptNumber));
                        created.start();
                        return stepExecutionRepository.save(created);
                    });
                    try {
                        WorkflowStep snapshot = new WorkflowStep(definition.name(), definition.type(),
                                definition.description(), definition.position(), definition.configurationJson());
                        StepExecutor executor = stepExecutors.stream()
                                .filter(candidate -> candidate.supports(definition.type()))
                                .findFirst().orElseThrow(() -> new IllegalArgumentException(
                                        "No executor registered for step type: " + definition.type()));
                        FutureTask<String> task = new FutureTask<>(() -> executor.execute(snapshot));
                        activeTasks.put(executionId, task);
                        stepExecutor.execute(task);
                        String output = task.get(Math.min(stepTimeoutSeconds,
                                Math.max(1, Duration.between(Instant.now(), deadline).toSeconds())), TimeUnit.SECONDS);
                        transactions.executeWithoutResult(status -> {
                            StepExecution current = stepExecutionRepository.findById(step.getId()).orElseThrow();
                            current.succeed(output);
                            stepExecutionRepository.save(current);
                        });
                        succeeded = stepExecutionRepository.findById(step.getId())
                                .map(current -> current.getStatus().name().equals("SUCCEEDED")).orElse(false);
                    } catch (CancellationException cancelled) {
                        activeTasks.remove(executionId);
                        if (isCancelled(executionId)) return;
                        failAttempt(step.getId(), "Step execution was cancelled unexpectedly.");
                        failExecution(executionId, "Step '" + definition.name() + "' was cancelled unexpectedly.");
                        return;
                    } catch (TimeoutException timeout) {
                        FutureTask<String> active = activeTasks.get(executionId);
                        if (active != null) active.cancel(true);
                        failAttempt(step.getId(), "Step timed out after " + stepTimeoutSeconds + " seconds.");
                    } catch (Exception exception) {
                        if (isCancelled(executionId)) {
                            activeTasks.remove(executionId);
                            return;
                        }
                        Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                        String message = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
                        failAttempt(step.getId(), message);
                        if (!(cause instanceof RetryableStepException)) {
                            activeTasks.remove(executionId);
                            failExecution(executionId, "Step '" + definition.name() + "' failed: " + message);
                            return;
                        }
                    }
                    activeTasks.remove(executionId);
                    if (!succeeded && isCancelled(executionId)) return;
                    if (!succeeded && attempt < maxAttempts) {
                        try {
                            Thread.sleep(Math.min(maxBackoffMillis,
                                    initialBackoffMillis * (1L << Math.min(attempt - 1, 20))));
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            cancelExecution(executionId);
                            return;
                        }
                    }
                }
                if (!succeeded) {
                    failExecution(executionId,
                            "Step '" + definition.name() + "' exhausted " + maxAttempts + " attempts.");
                    return;
                }
            }
            executionRepository.completeIfRunning(executionId, ExecutionStatus.RUNNING,
                    ExecutionStatus.COMPLETED, Instant.now());
        } catch (RuntimeException exception) {
            if (!isCancelled(executionId)) {
                failExecution(executionId,
                        exception.getMessage() == null ? "Workflow execution failed" : exception.getMessage());
            }
        } finally {
            activeTasks.remove(executionId);
        }
    }

    public void cancelActiveTask(UUID executionId) {
        FutureTask<String> task = activeTasks.get(executionId);
        if (task != null) task.cancel(true);
    }

    private boolean isCancelled(UUID id) {
        return executionRepository.findById(id)
                .map(execution -> execution.getStatus() == ExecutionStatus.CANCELLED).orElse(true);
    }

    private void failAttempt(Long id, String message) {
        transactions.executeWithoutResult(status -> {
            StepExecution current = stepExecutionRepository.findById(id).orElseThrow();
            current.fail(message);
            stepExecutionRepository.save(current);
        });
    }

    private void failExecution(UUID id, String message) {
        transactions.executeWithoutResult(status -> {
            WorkflowExecution execution = executionRepository.findById(id).orElseThrow();
            if (execution.getStatus() == ExecutionStatus.RUNNING) {
                execution.fail(message);
                executionRepository.save(execution);
            }
        });
    }

    private void cancelExecution(UUID id) {
        transactions.executeWithoutResult(status -> {
            executionRepository.cancelIfActive(id, List.of(ExecutionStatus.PENDING, ExecutionStatus.RUNNING),
                    ExecutionStatus.CANCELLED, "Execution cancelled by request.", Instant.now());
        });
    }

    private record StepDefinition(Long id, String name, String type, String description,
            Integer position, String configurationJson) {}
}
