package com.agentflow.execution.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.agentflow.execution.domain.ExecutionStatus;
import com.agentflow.execution.domain.StepExecutionStatus;
import com.agentflow.execution.infrastructure.StepExecutionRepository;
import com.agentflow.execution.infrastructure.WorkflowExecutionRepository;
import com.agentflow.workflow.domain.Workflow;
import com.agentflow.workflow.domain.WorkflowStep;
import com.agentflow.workflow.infrastructure.WorkflowRepository;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class WorkflowExecutionAsyncIntegrationTest {
    @Autowired private WorkflowRepository workflowRepository;
    @Autowired private WorkflowExecutionService executionService;
    @Autowired private WorkflowExecutionRepository executionRepository;
    @Autowired private StepExecutionRepository stepExecutionRepository;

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
}
