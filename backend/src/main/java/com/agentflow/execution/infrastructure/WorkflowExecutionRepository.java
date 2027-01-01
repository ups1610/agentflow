package com.agentflow.execution.infrastructure;

import com.agentflow.execution.domain.ExecutionStatus;
import com.agentflow.execution.domain.WorkflowExecution;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface WorkflowExecutionRepository extends JpaRepository<WorkflowExecution, UUID> {
    List<WorkflowExecution> findByWorkflowIdOrderByCreatedAtDesc(UUID workflowId);

    List<WorkflowExecution> findByStatus(ExecutionStatus status);

    Optional<WorkflowExecution> findByIdempotencyKey(String idempotencyKey);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update WorkflowExecution e set e.status = :cancelled, "
            + "e.errorMessage = :message, e.completedAt = :completedAt "
            + "where e.id = :id and e.status in :activeStatuses")
    int cancelIfActive(@Param("id") UUID id, @Param("activeStatuses") List<ExecutionStatus> activeStatuses,
            @Param("cancelled") ExecutionStatus cancelled, @Param("message") String message,
            @Param("completedAt") Instant completedAt);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update WorkflowExecution e set e.status = :completed, e.completedAt = :completedAt "
            + "where e.id = :id and e.status = :running")
    int completeIfRunning(@Param("id") UUID id, @Param("running") ExecutionStatus running,
            @Param("completed") ExecutionStatus completed, @Param("completedAt") Instant completedAt);
}
