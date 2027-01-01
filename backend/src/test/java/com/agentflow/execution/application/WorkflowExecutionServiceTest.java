package com.agentflow.execution.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.agentflow.execution.domain.ExecutionStatus;
import com.agentflow.execution.domain.WorkflowExecution;
import com.agentflow.execution.infrastructure.StepExecutionRepository;
import com.agentflow.execution.infrastructure.WorkflowExecutionRepository;
import com.agentflow.workflow.domain.Workflow;
import com.agentflow.workflow.infrastructure.WorkflowRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
class WorkflowExecutionServiceTest {
    @Mock private WorkflowRepository workflowRepository;
    @Mock private WorkflowExecutionRepository executionRepository;
    @Mock private StepExecutionRepository stepExecutionRepository;
    @Mock private WorkflowExecutionWorker executionWorker;
    private WorkflowExecutionService executionService;

    @BeforeEach
    void setUp() {
        executionService = new WorkflowExecutionService(
                workflowRepository, executionRepository, stepExecutionRepository, executionWorker);
    }

    @Test
    void createsPendingExecutionForBackgroundProcessing() {
        UUID workflowId = UUID.randomUUID();
        when(workflowRepository.findById(workflowId))
                .thenReturn(Optional.of(new Workflow("Demo workflow", "Test workflow")));
        when(executionRepository.save(org.mockito.ArgumentMatchers.any(WorkflowExecution.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(stepExecutionRepository.findByExecutionIdOrderByPositionAscAttemptNumberAsc(
                org.mockito.ArgumentMatchers.any())).thenReturn(List.of());

        TransactionSynchronizationManager.initSynchronization();
        try {
            var response = executionService.execute(workflowId);
            assertThat(response.workflowId()).isEqualTo(workflowId);
            assertThat(response.status()).isEqualTo(ExecutionStatus.PENDING);
            assertThat(response.startedAt()).isNull();
            assertThat(response.completedAt()).isNull();
            assertThat(response.steps()).isEmpty();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void rejectsExecutionForUnknownWorkflow() {
        UUID workflowId = UUID.randomUUID();
        when(workflowRepository.findById(workflowId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> executionService.execute(workflowId))
                .isInstanceOf(com.agentflow.workflow.application.WorkflowNotFoundException.class);
    }
}
