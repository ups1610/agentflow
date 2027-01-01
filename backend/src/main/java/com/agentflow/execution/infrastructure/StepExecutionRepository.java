package com.agentflow.execution.infrastructure;

import com.agentflow.execution.domain.StepExecution;
import com.agentflow.execution.domain.StepExecutionStatus;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StepExecutionRepository extends JpaRepository<StepExecution, Long> {
    List<StepExecution> findByExecutionIdOrderByPositionAscAttemptNumberAsc(UUID executionId);\n    List<StepExecution> findByExecutionIdOrderByPositionAsc(UUID executionId);
    List<StepExecution> findByExecutionIdAndStatus(UUID executionId, StepExecutionStatus status);
}
