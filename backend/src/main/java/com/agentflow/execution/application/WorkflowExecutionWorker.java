package com.agentflow.execution.application;

import com.agentflow.execution.domain.ExecutionStatus;
import com.agentflow.execution.domain.StepExecution;
import com.agentflow.execution.domain.WorkflowExecution;
import com.agentflow.execution.infrastructure.StepExecutionRepository;
import com.agentflow.execution.infrastructure.WorkflowExecutionRepository;
import com.agentflow.workflow.domain.Workflow;
import com.agentflow.workflow.domain.WorkflowStep;
import com.agentflow.workflow.infrastructure.WorkflowRepository;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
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
    private final Map<UUID, Set<FutureTask<StepOutcome>>> activeTasks = new ConcurrentHashMap<>();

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
        Set<FutureTask<StepOutcome>> tasks = ConcurrentHashMap.newKeySet();
        activeTasks.put(executionId, tasks);
        try {
            List<StepDefinition> definitions = transactions.execute(status -> {
                WorkflowExecution execution = executionRepository.findById(executionId).orElseThrow();
                if (execution.getStatus() == ExecutionStatus.CANCELLED) return List.of();
                Workflow workflow = workflowRepository.findById(execution.getWorkflowId()).orElseThrow();
                execution.start();
                executionRepository.save(execution);
                return workflow.getSteps().stream()
                        .map(step -> new StepDefinition(step.getId(), step.getName(), step.getType(),
                                step.getDescription(), step.getPosition(), step.getConfigurationJson(),
                                step.getDependsOn())).toList();
            });
            if (definitions.isEmpty()) return;

            Map<Integer, StepDefinition> remaining = new LinkedHashMap<>();
            definitions.stream().sorted(Comparator.comparing(StepDefinition::position))
                    .forEach(step -> remaining.put(step.position(), step));
            Set<Integer> succeeded = new HashSet<>();

            while (!remaining.isEmpty()) {
                if (isCancelled(executionId)) return;
                if (Instant.now().isAfter(deadline)) {
                    failExecution(executionId, "Workflow timeout exceeded.");
                    skipRemaining(executionId, remaining.values(), "Workflow timed out before this step became ready.");
                    return;
                }

                List<StepDefinition> ready = remaining.values().stream()
                        .filter(step -> succeeded.containsAll(step.dependsOn()))
                        .toList();
                if (ready.isEmpty()) {
                    failExecution(executionId, "Workflow dependency graph could not be scheduled.");
                    skipRemaining(executionId, remaining.values(), "Step was not scheduled because dependencies could not be resolved.");
                    return;
                }

                Map<Integer, FutureTask<StepOutcome>> batch = new LinkedHashMap<>();
                for (StepDefinition definition : ready) {
                    FutureTask<StepOutcome> task = new FutureTask<>(() -> executeStep(executionId, definition, deadline));
                    batch.put(definition.position(), task);
                    tasks.add(task);
                    stepExecutor.execute(task);
                }

                String failure = null;
                for (StepDefinition definition : ready) {
                    FutureTask<StepOutcome> task = batch.get(definition.position());
                    try {
                        long remainingSeconds = Math.max(1, java.time.Duration.between(Instant.now(), deadline).toSeconds());
                        StepOutcome outcome = task.get(Math.min(stepTimeoutSeconds * maxAttempts + maxBackoffMillis * maxAttempts / 1000 + 1, remainingSeconds), TimeUnit.SECONDS);
                        if (!outcome.succeeded()) {
                            if (failure == null) failure = "Step '" + definition.name() + "' failed: " + outcome.message();
                        } else {
                            succeeded.add(definition.position());
                            remaining.remove(definition.position());
                        }
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        batch.values().forEach(active -> active.cancel(true));
                        cancelExecution(executionId);
                        return;
                    } catch (CancellationException cancelled) {
                        if (isCancelled(executionId)) return;
                        if (failure == null) failure = "Step '" + definition.name() + "' was cancelled unexpectedly.";
                    } catch (TimeoutException timeout) {
                        task.cancel(true);
                        cancelRunningStep(executionId, definition.position(),
                                "Cancelled because the step execution deadline was exceeded.");
                        if (failure == null) failure = "Step '" + definition.name() + "' exceeded its execution deadline.";
                    } catch (ExecutionException exception) {
                        Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                        if (failure == null) failure = "Step '" + definition.name() + "' failed: " + cause.getMessage();
                    } finally {
                        // A ready step has already received an execution attempt (or timed out).
                        // Do not create a second synthetic SKIPPED attempt for it below.
                        remaining.remove(definition.position());
                        tasks.remove(task);
                    }
                }

                if (failure != null) {
                    batch.values().forEach(task -> { if (!task.isDone()) task.cancel(true); tasks.remove(task); });
                    if (isCancelled(executionId)) return;
                    cancelOutstandingSteps(executionId, "Cancelled because a parallel step failed.");
                    failExecution(executionId, failure);
                    skipRemaining(executionId, remaining.values(), "Skipped because an upstream dependency failed.");
                    return;
                }
            }
            executionRepository.completeIfRunning(executionId, ExecutionStatus.RUNNING,
                    ExecutionStatus.COMPLETED, Instant.now());
        } catch (RuntimeException exception) {
            if (!isCancelled(executionId)) failExecution(executionId,
                    exception.getMessage() == null ? "Workflow execution failed" : exception.getMessage());
        } finally {
            tasks.forEach(task -> { if (!task.isDone()) task.cancel(true); });
            activeTasks.remove(executionId);
        }
    }

    private StepOutcome executeStep(UUID executionId, StepDefinition definition, Instant deadline) throws Exception {
        WorkflowStep snapshot = new WorkflowStep(definition.name(), definition.type(),
                definition.description(), definition.position(), definition.configurationJson(), definition.dependsOn());

        String lastMessage = "Step failed.";
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            final int attemptNumber = attempt;
            if (isCancelled(executionId)) throw new CancellationException("Workflow cancelled.");
            if (Instant.now().isAfter(deadline)) return new StepOutcome(false, "Workflow timeout exceeded.");
            StepExecution step = transactions.execute(status -> {
                StepExecution created = stepExecutionRepository.save(new StepExecution(executionId,
                        definition.id(), definition.name(), definition.type(), definition.position(), attemptNumber));
                created.start();
                return stepExecutionRepository.save(created);
            });
            try {
                StepExecutor executor = stepExecutors.stream()
                        .filter(candidate -> candidate.supports(definition.type()))
                        .findFirst().orElseThrow(() -> new IllegalArgumentException(
                                "No executor registered for step type: " + definition.type()));
                String output = executor.execute(snapshot);
                transactions.executeWithoutResult(status -> {
                    StepExecution current = stepExecutionRepository.findById(step.getId()).orElseThrow();
                    current.succeed(output);
                    stepExecutionRepository.save(current);
                });
                boolean succeeded = stepExecutionRepository.findById(step.getId())
                        .map(current -> current.getStatus().name().equals("SUCCEEDED")).orElse(false);
                if (succeeded) return new StepOutcome(true, output);
                if (isCancelled(executionId)) throw new CancellationException("Workflow cancelled.");
                return new StepOutcome(false, "Step could not transition to SUCCEEDED.");
            } catch (CancellationException cancelled) {
                throw cancelled;
            } catch (Exception exception) {
                // Cancellation may interrupt an executor while it is running. Do not turn
                // that interruption into a FAILED attempt after the execution was cancelled.
                if (isCancelled(executionId)) {
                    transactions.executeWithoutResult(status -> {
                        StepExecution current = stepExecutionRepository.findById(step.getId()).orElseThrow();
                        current.cancel("Execution cancelled.");
                        stepExecutionRepository.save(current);
                    });
                    throw new CancellationException("Workflow cancelled.");
                }
                lastMessage = exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
                String message = lastMessage;
                transactions.executeWithoutResult(status -> {
                    StepExecution current = stepExecutionRepository.findById(step.getId()).orElseThrow();
                    current.fail(message);
                    stepExecutionRepository.save(current);
                });
                if (!(exception instanceof RetryableStepException) || attempt == maxAttempts) {
                    return new StepOutcome(false, lastMessage);
                }
                long delay = Math.min(maxBackoffMillis, initialBackoffMillis * (1L << Math.min(attempt - 1, 20)));
                if (delay > 0) Thread.sleep(delay);
            }
        }
        return new StepOutcome(false, lastMessage);
    }

    public void cancelActiveTask(UUID executionId) {
        Set<FutureTask<StepOutcome>> tasks = activeTasks.get(executionId);
        if (tasks != null) tasks.forEach(task -> task.cancel(true));
    }

    private boolean isCancelled(UUID id) {
        return executionRepository.findById(id)
                .map(execution -> execution.getStatus() == ExecutionStatus.CANCELLED).orElse(true);
    }

    private void skipRemaining(UUID executionId, Collection<StepDefinition> remaining, String reason) {
        transactions.executeWithoutResult(status -> {
            for (StepDefinition definition : remaining) {
                StepExecution skipped = new StepExecution(executionId, definition.id(), definition.name(),
                        definition.type(), definition.position());
                skipped.skip(reason);
                stepExecutionRepository.save(skipped);
            }
        });
    }

    private void cancelOutstandingSteps(UUID executionId, String reason) {
        transactions.executeWithoutResult(status ->
                stepExecutionRepository.findByExecutionIdAndStatus(executionId,
                        com.agentflow.execution.domain.StepExecutionStatus.RUNNING).forEach(step -> {
                    step.cancel(reason);
                    stepExecutionRepository.save(step);
                }));
    }

    private void cancelRunningStep(UUID executionId, Integer position, String reason) {
        transactions.executeWithoutResult(status ->
                stepExecutionRepository.findByExecutionIdAndStatus(executionId,
                        com.agentflow.execution.domain.StepExecutionStatus.RUNNING).stream()
                        .filter(step -> step.getPosition().equals(position))
                        .forEach(step -> {
                            step.cancel(reason);
                            stepExecutionRepository.save(step);
                        }));
    }

    private void cancelExecution(UUID id) {
        executionRepository.cancelIfActive(id, List.of(ExecutionStatus.PENDING, ExecutionStatus.RUNNING),
                ExecutionStatus.CANCELLED, "Execution interrupted.", Instant.now());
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

    private record StepDefinition(Long id, String name, String type, String description,
            Integer position, String configurationJson, List<Integer> dependsOn) {}
    private record StepOutcome(boolean succeeded, String message) {}
}
