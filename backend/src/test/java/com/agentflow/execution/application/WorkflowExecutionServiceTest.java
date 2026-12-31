package com.agentflow.execution.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.agentflow.execution.domain.ExecutionStatus;
import com.agentflow.execution.domain.WorkflowExecution;
import com.agentflow.execution.infrastructure.WorkflowExecutionRepository;
import com.agentflow.workflow.domain.Workflow;
import com.agentflow.workflow.infrastructure.WorkflowRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WorkflowExecutionServiceTest {

    @Mock
    private WorkflowRepository workflowRepository;

    @Mock
    private WorkflowExecutionRepository executionRepository;

    private WorkflowExecutionService executionService;

    @BeforeEach
    void setUp() {
        executionService = new WorkflowExecutionService(workflowRepository, executionRepository);
        when(executionRepository.save(any(WorkflowExecution.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createsCompletedExecutionForExistingWorkflow() {
        UUID workflowId = UUID.randomUUID();
        when(workflowRepository.findById(workflowId))
                .thenReturn(Optional.of(new Workflow("Demo workflow", "Test workflow")));

        var response = executionService.execute(workflowId);

        assertThat(response.workflowId()).isEqualTo(workflowId);
        assertThat(response.status()).isEqualTo(ExecutionStatus.COMPLETED);
        assertThat(response.startedAt()).isNotNull();
        assertThat(response.completedAt()).isNotNull();
        assertThat(response.errorMessage()).isNull();
    }

    @Test
    void rejectsExecutionForUnknownWorkflow() {
        UUID workflowId = UUID.randomUUID();
        when(workflowRepository.findById(workflowId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> executionService.execute(workflowId))
                .isInstanceOf(com.agentflow.workflow.application.WorkflowNotFoundException.class);
    }
}
