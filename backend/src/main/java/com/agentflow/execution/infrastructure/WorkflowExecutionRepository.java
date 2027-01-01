package com.agentflow.execution.infrastructure;

import com.agentflow.execution.domain.ExecutionStatus;
import com.agentflow.execution.domain.WorkflowExecution;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkflowExecutionRepository extends JpaRepository<WorkflowExecution, UUID> {
    List<WorkflowExecution> findByWorkflowIdOrderByCreatedAtDesc(UUID workflowId);

    List<WorkflowExecution> findByStatus(ExecutionStatus status);

    Optional<WorkflowExecution> findByIdempotencyKey(String idempotencyKey);
}
