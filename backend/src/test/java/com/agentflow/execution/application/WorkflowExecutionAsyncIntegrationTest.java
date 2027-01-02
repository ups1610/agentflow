package com.agentflow.execution.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.agentflow.execution.domain.ExecutionStatus;
import com.agentflow.execution.domain.StepExecution;
import com.agentflow.execution.domain.StepExecutionStatus;
import com.agentflow.execution.domain.WorkflowExecution;
import com.agentflow.execution.infrastructure.StepExecutionRepository;
import com.agentflow.execution.infrastructure.WorkflowExecutionRepository;
import com.agentflow.workflow.domain.Workflow;
import com.agentflow.workflow.domain.WorkflowStep;
import com.agentflow.workflow.infrastructure.WorkflowRepository;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
@Import(WorkflowExecutionAsyncIntegrationTest.TestConfig.class)
class WorkflowExecutionAsyncIntegrationTest {
    @Autowired private WorkflowRepository workflowRepository;
    @Autowired private WorkflowExecutionService executionService;
    @Autowired private WorkflowExecutionRecovery executionRecovery;
    @Autowired private WorkflowExecutionRepository executionRepository;
    @Autowired private StepExecutionRepository stepExecutionRepository;
    @Autowired private ControlledStepExecutor controlledStepExecutor;

    @Test
    void executesMultipleStepsInBackgroundAndPersistsEachStepResult() {
        Workflow workflow = new Workflow("Async integration " + UUID.randomUUID(), "Integration test");
        workflow.addStep(new WorkflowStep("First step", "MOCK", "First", 0, "{}"));
        workflow.addStep(new WorkflowStep("Second step", "MOCK", "Second", 1, "{}"));
        workflow = workflowRepository.saveAndFlush(workflow);

        var accepted = executionService.execute(workflow.getId());

        assertThat(accepted.status()).isIn(ExecutionStatus.PENDING, ExecutionStatus.RUNNING, ExecutionStatus.COMPLETED);
        assertThat(accepted.id()).isNotNull();

        UUID executionId = accepted.id();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            var persisted = executionRepository.findById(executionId).orElseThrow();
            assertThat(persisted.getStatus()).isEqualTo(ExecutionStatus.COMPLETED);
            var steps = stepExecutionRepository.findByExecutionIdOrderByPositionAsc(executionId);
            assertThat(steps).hasSize(2);
            assertThat(steps).allSatisfy(step -> {
                assertThat(step.getStatus()).isEqualTo(StepExecutionStatus.SUCCEEDED);
                assertThat(step.getOutput()).contains("executed successfully");
                assertThat(step.getStartedAt()).isNotNull();
                assertThat(step.getCompletedAt()).isNotNull();
            });
        });
    }

    @Test
    void recoveryResumesPendingExecutionsAndFailsInterruptedRunningExecutions() {
        Workflow workflow = new Workflow("Recovery integration " + UUID.randomUUID(), "Recovery test");
        workflow.addStep(new WorkflowStep("Recoverable step", "MOCK", "Safe to resume", 0, "{}"));
        workflow = workflowRepository.saveAndFlush(workflow);

        WorkflowExecution pending = executionRepository.saveAndFlush(new WorkflowExecution(workflow.getId()));

        WorkflowExecution interrupted = new WorkflowExecution(workflow.getId());
        interrupted.start();
        interrupted = executionRepository.saveAndFlush(interrupted);
        StepExecution runningStep = new StepExecution(
                interrupted.getId(), null, "Interrupted step", "MOCK", 0);
        runningStep.start();
        stepExecutionRepository.saveAndFlush(runningStep);

        executionRecovery.recoverAfterStartup();

        UUID pendingId = pending.getId();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(executionRepository.findById(pendingId).orElseThrow().getStatus())
                        .isEqualTo(ExecutionStatus.COMPLETED));

        var failedExecution = executionRepository.findById(interrupted.getId()).orElseThrow();
        assertThat(failedExecution.getStatus()).isEqualTo(ExecutionStatus.FAILED);
        assertThat(failedExecution.getErrorMessage()).contains("application restart");
        var failedStep = stepExecutionRepository.findById(runningStep.getId()).orElseThrow();
        assertThat(failedStep.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
        assertThat(failedStep.getErrorMessage()).contains("duplicate side effects");
    }


    @Test
    void cancellationWinsOverLateWorkerCompletionAndStepUpdates() {
        Workflow workflow = workflowRepository.saveAndFlush(
                new Workflow("Cancellation race " + UUID.randomUUID(), "Cancellation test"));
        WorkflowExecution execution = new WorkflowExecution(workflow.getId());
        execution.start();
        execution = executionRepository.saveAndFlush(execution);

        StepExecution runningStep = new StepExecution(
                execution.getId(), null, "Long-running step", "MOCK", 0);
        runningStep.start();
        runningStep = stepExecutionRepository.saveAndFlush(runningStep);

        var cancelled = executionService.cancel(execution.getId());

        assertThat(cancelled.status()).isEqualTo(ExecutionStatus.CANCELLED);
        assertThat(cancelled.steps()).hasSize(1);
        assertThat(cancelled.steps().get(0).status()).isEqualTo(StepExecutionStatus.CANCELLED);

        StepExecution lateUpdate = stepExecutionRepository.findById(runningStep.getId()).orElseThrow();
        lateUpdate.succeed("late result");
        lateUpdate.fail("late failure");
        stepExecutionRepository.saveAndFlush(lateUpdate);

        assertThat(executionRepository.completeIfRunning(execution.getId(), ExecutionStatus.RUNNING,
                ExecutionStatus.COMPLETED, java.time.Instant.now())).isZero();
        assertThat(executionRepository.findById(execution.getId()).orElseThrow().getStatus())
                .isEqualTo(ExecutionStatus.CANCELLED);
        assertThat(stepExecutionRepository.findById(runningStep.getId()).orElseThrow().getStatus())
                .isEqualTo(StepExecutionStatus.CANCELLED);
    }

    @Test
    void repeatedRequestWithSameIdempotencyKeyReturnsOriginalExecution() {
        Workflow workflow = new Workflow("Idempotency integration " + UUID.randomUUID(), "Idempotency test");
        workflow.addStep(new WorkflowStep("Single step", "MOCK", "Idempotency", 0, "{}"));
        workflow = workflowRepository.saveAndFlush(workflow);

        String key = "onboarding-" + UUID.randomUUID();
        var first = executionService.execute(workflow.getId(), key);
        var duplicate = executionService.execute(workflow.getId(), key);

        assertThat(duplicate.id()).isEqualTo(first.id());
        assertThat(executionRepository.findByIdempotencyKey(key)).isPresent();
        assertThat(executionRepository.findByWorkflowIdOrderByCreatedAtDesc(workflow.getId()))
                .hasSize(1);
    }

    @Test
    void rejectsIdempotencyKeyReusedForAnotherWorkflow() {
        Workflow firstWorkflow = workflowRepository.saveAndFlush(
                new Workflow("First idempotency workflow " + UUID.randomUUID(), "First"));
        Workflow secondWorkflow = workflowRepository.saveAndFlush(
                new Workflow("Second idempotency workflow " + UUID.randomUUID(), "Second"));

        String key = "shared-key-" + UUID.randomUUID();
        executionService.execute(firstWorkflow.getId(), key);

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> executionService.execute(secondWorkflow.getId(), key))
                .isInstanceOf(IdempotencyKeyConflictException.class);
    }
    @Test
    void dagJoinStepRunsOnlyAfterBothDependenciesSucceed() {
        Workflow workflow = new Workflow("DAG join " + UUID.randomUUID(), "DAG dependency test");
        workflow.addStep(new WorkflowStep("Branch A", "MOCK", "A", 0, "{}", java.util.List.of()));
        workflow.addStep(new WorkflowStep("Branch B", "MOCK", "B", 1, "{}", java.util.List.of()));
        workflow.addStep(new WorkflowStep("Join", "MOCK", "Join", 2, "{}", java.util.List.of(0, 1)));
        workflow = workflowRepository.saveAndFlush(workflow);

        UUID executionId = executionService.execute(workflow.getId()).id();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(executionRepository.findById(executionId).orElseThrow().getStatus())
                    .isEqualTo(ExecutionStatus.COMPLETED);
            var steps = stepExecutionRepository.findByExecutionIdOrderByPositionAsc(executionId);
            assertThat(steps).hasSize(3);
            assertThat(steps).allSatisfy(step ->
                    assertThat(step.getStatus()).isEqualTo(StepExecutionStatus.SUCCEEDED));
            assertThat(steps.get(2).getStartedAt()).isAfterOrEqualTo(steps.get(0).getCompletedAt());
            assertThat(steps.get(2).getStartedAt()).isAfterOrEqualTo(steps.get(1).getCompletedAt());
        });
    }

    @Test
    void failedDependencySkipsDownstreamSteps() {
        Workflow workflow = new Workflow("DAG failure " + UUID.randomUUID(), "DAG failure propagation test");
        workflow.addStep(new WorkflowStep("Unsupported", "UNKNOWN", "Must fail", 0, "{}", java.util.List.of()));
        workflow.addStep(new WorkflowStep("Downstream", "MOCK", "Must be skipped", 1, "{}", java.util.List.of(0)));
        workflow = workflowRepository.saveAndFlush(workflow);

        UUID executionId = executionService.execute(workflow.getId()).id();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(executionRepository.findById(executionId).orElseThrow().getStatus())
                    .isEqualTo(ExecutionStatus.FAILED);
            var steps = stepExecutionRepository.findByExecutionIdOrderByPositionAsc(executionId);
            assertThat(steps).hasSize(2);
            assertThat(steps.get(0).getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(steps.get(1).getStatus()).isEqualTo(StepExecutionStatus.SKIPPED);
        });
    }

    @Test
    void independentDagStepsExecuteConcurrently() throws InterruptedException {
        controlledStepExecutor.arm(2);
        Workflow workflow = new Workflow("DAG parallel " + UUID.randomUUID(), "Parallel branch test");
        workflow.addStep(new WorkflowStep("Parallel A", "BLOCKING_TEST", "A", 0, "{}", java.util.List.of()));
        workflow.addStep(new WorkflowStep("Parallel B", "BLOCKING_TEST", "B", 1, "{}", java.util.List.of()));
        workflow = workflowRepository.saveAndFlush(workflow);

        UUID executionId = executionService.execute(workflow.getId()).id();
        try {
            assertThat(controlledStepExecutor.awaitBothStarted(5, TimeUnit.SECONDS))
                    .as("both independent steps should start before either is released")
                    .isTrue();
        } finally {
            controlledStepExecutor.release();
        }

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(executionRepository.findById(executionId).orElseThrow().getStatus())
                    .isEqualTo(ExecutionStatus.COMPLETED);
            var steps = stepExecutionRepository.findByExecutionIdOrderByPositionAsc(executionId);
            assertThat(steps).hasSize(2);
            assertThat(steps).allSatisfy(step ->
                    assertThat(step.getStatus()).isEqualTo(StepExecutionStatus.SUCCEEDED));
        });
    }

    @Test
    void cancellingParallelDagCancelsEveryActiveStep() throws InterruptedException {
        controlledStepExecutor.arm(2);
        Workflow workflow = new Workflow("DAG cancellation " + UUID.randomUUID(), "Parallel cancellation test");
        workflow.addStep(new WorkflowStep("Active A", "BLOCKING_TEST", "A", 0, "{}", java.util.List.of()));
        workflow.addStep(new WorkflowStep("Active B", "BLOCKING_TEST", "B", 1, "{}", java.util.List.of()));
        workflow = workflowRepository.saveAndFlush(workflow);

        UUID executionId = executionService.execute(workflow.getId()).id();
        try {
            assertThat(controlledStepExecutor.awaitBothStarted(5, TimeUnit.SECONDS))
                    .as("both parallel steps should be active before cancellation")
                    .isTrue();

            var cancelled = executionService.cancel(executionId);
            assertThat(cancelled.status()).isEqualTo(ExecutionStatus.CANCELLED);

            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                var steps = stepExecutionRepository.findByExecutionIdOrderByPositionAsc(executionId);
                assertThat(steps).hasSize(2);
                assertThat(steps).allSatisfy(step ->
                        assertThat(step.getStatus()).isEqualTo(StepExecutionStatus.CANCELLED));
            });
        } finally {
            controlledStepExecutor.release();
        }
    }

    @TestConfiguration
    static class TestConfig {
        @Bean
        ControlledStepExecutor controlledStepExecutor() {
            return new ControlledStepExecutor();
        }
    }

    static class ControlledStepExecutor implements StepExecutor {
        private final AtomicReference<CountDownLatch> started = new AtomicReference<>(new CountDownLatch(0));
        private final AtomicReference<CountDownLatch> release = new AtomicReference<>(new CountDownLatch(0));

        void arm(int parallelSteps) {
            started.set(new CountDownLatch(parallelSteps));
            release.set(new CountDownLatch(1));
        }

        boolean awaitBothStarted(long timeout, TimeUnit unit) throws InterruptedException {
            return started.get().await(timeout, unit);
        }

        void release() {
            release.get().countDown();
        }

        @Override
        public boolean supports(String stepType) {
            return "BLOCKING_TEST".equalsIgnoreCase(stepType);
        }

        @Override
        public String execute(WorkflowStep step) {
            started.get().countDown();
            try {
                if (!release.get().await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Test step was not released.");
                }
                return "Controlled step '" + step.getName() + "' completed.";
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Test step interrupted.", interrupted);
            }
        }
    }

}
