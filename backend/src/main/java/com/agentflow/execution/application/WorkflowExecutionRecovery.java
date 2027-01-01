package com.agentflow.execution.application;

import com.agentflow.execution.domain.ExecutionStatus;
import com.agentflow.execution.domain.StepExecution;
import com.agentflow.execution.domain.StepExecutionStatus;
import com.agentflow.execution.domain.WorkflowExecution;
import com.agentflow.execution.infrastructure.StepExecutionRepository;
import com.agentflow.execution.infrastructure.WorkflowExecutionRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reconciles persisted executions after a process restart.
 *
 * PENDING executions have not started any step and can safely be dispatched.
 * RUNNING executions are failed rather than replayed because a step may have
 * performed an external side effect before the process stopped.
 */
@Component
public class WorkflowExecutionRecovery {
    private static final Logger log = LoggerFactory.getLogger(WorkflowExecutionRecovery.class);
    private static final String INTERRUPTED_MESSAGE =
            "Execution interrupted by application restart; automatic replay was skipped to avoid duplicate side effects.";

    private final WorkflowExecutionRepository executionRepository;
    private final StepExecutionRepository stepExecutionRepository;
    private final WorkflowExecutionWorker executionWorker;

    public WorkflowExecutionRecovery(WorkflowExecutionRepository executionRepository,
            StepExecutionRepository stepExecutionRepository,
            WorkflowExecutionWorker executionWorker) {
        this.executionRepository = executionRepository;
        this.stepExecutionRepository = stepExecutionRepository;
        this.executionWorker = executionWorker;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void recoverAfterStartup() {
        List<WorkflowExecution> pending = executionRepository.findByStatus(ExecutionStatus.PENDING);
        pending.forEach(execution -> {
            log.info("Resuming pending workflow execution {}", execution.getId());
            executionWorker.executeAsync(execution.getId());
        });

        List<WorkflowExecution> running = executionRepository.findByStatus(ExecutionStatus.RUNNING);
        for (WorkflowExecution execution : running) {
            stepExecutionRepository.findByExecutionIdAndStatus(
                    execution.getId(), StepExecutionStatus.RUNNING)
                    .forEach(step -> {
                        step.fail(INTERRUPTED_MESSAGE);
                        stepExecutionRepository.save(step);
                    });
            execution.fail(INTERRUPTED_MESSAGE);
            executionRepository.save(execution);
            log.warn("Marked interrupted workflow execution {} as FAILED", execution.getId());
        }
    }
}
