package com.agentflow.workflow.infrastructure;

import com.agentflow.workflow.domain.Workflow;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkflowRepository extends JpaRepository<Workflow, UUID> {
}
