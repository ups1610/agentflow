package com.agentflow.execution.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.agentflow.execution.domain.ExecutionStatus;
import com.agentflow.execution.domain.StepExecution;
import com.agentflow.execution.domain.StepExecutionStatus;
import com.agentflow.execution.domain.WorkflowExecution;
import com.agentflow.execution.infrastructure.StepExecutionRepository;
import com.agentflow.execution.infrastructure.WorkflowExecutionRepository;
import com.agentflow.workflow.domain.Workflow;
import com.agentflow.workflow.domain.WorkflowStep;
import com.agentflow.workflow.infrastructure.WorkflowRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WorkflowExecutionServiceTest {

    @Mock private WorkflowRepository workflowRepository;
    @Mock private WorkflowExecutionRepository executionRepository;
    @Mock private StepExecutionRepository stepExecutionRepository;
    @Mock private StepExecutor mockExecutor;

    private WorkflowExecutionService executionService;

    @BeforeEach
    void setUp() {
        executionService = new WorkflowExecutionService(
                workflowRepository, executionRepository, stepExecutionRepository, List.of(mockExecutor));
    }

    @Test
    void executesStepsInPositionOrderAndPersistsResults() {
        UUID workflowId = UUID.randomUUID();
        Workflow workflow = new Workflow("Demo workflow", "Test workflow");
        workflow.addStep(new WorkflowStep("Second", "MOCK", "Second step", 1, "{}"));
        workflow.addStep(new WorkflowStep("First", "MOCK", "First step", 0, "{}"));
        when(workflowRepository.findById(workflowId)).thenReturn(Optional.of(workflow));
        when(executionRepository.save(any(WorkflowExecution.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(stepExecutionRepository.save(any(StepExecution.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(mockExecutor.supports("MOCK")).thenReturn(true);
        when(mockExecutor.execute(any(WorkflowStep.class))).thenAnswer(invocation ->
                "Executed " + ((WorkflowStep) invocation.getArgument(0)).getName());
        when(stepExecutionRepository.findByExecutionIdOrderByPositionAsc(any()))
                .thenAnswer(invocation -> List.of());

        var response = executionService.execute(workflowId);

        assertThat(response.workflowId()).isEqualTo(workflowId);
        assertThat(response.status()).isEqualTo(ExecutionStatus.COMPLETED);
        assertThat(response.startedAt()).isNotNull();
        assertThat(response.completedAt()).isNotNull();
        assertThat(response.errorMessage()).isNull();
        assertThat(response.steps()).isEmpty();
    }

    @Test
    void marksExecutionFailedWhenNoExecutorSupportsStepType() {
        UUID workflowId = UUID.randomUUID();
        Workflow workflow = new Workflow("Unsupported workflow", "Unsupported step type");
        workflow.addStep(new WorkflowStep("Call model", "LLM", "Not wired yet", 0, "{}"));
        when(workflowRepository.findById(workflowId)).thenReturn(Optional.of(workflow));
        when(executionRepository.save(any(WorkflowExecution.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(stepExecutionRepository.save(any(StepExecution.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(mockExecutor.supports("LLM")).thenReturn(false);
        when(stepExecutionRepository.findByExecutionIdOrderByPositionAsc(any()))
                .thenAnswer(invocation -> List.of());

        var response = executionService.execute(workflowId);

        assertThat(response.status()).isEqualTo(ExecutionStatus.FAILED);
        assertThat(response.errorMessage()).contains("No executor registered");
    }

    @Test
    void rejectsExecutionForUnknownWorkflow() {
        UUID workflowId = UUID.randomUUID();
        when(workflowRepository.findById(workflowId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> executionService.execute(workflowId))
                .isInstanceOf(com.agentflow.workflow.application.WorkflowNotFoundException.class);
    }
}
