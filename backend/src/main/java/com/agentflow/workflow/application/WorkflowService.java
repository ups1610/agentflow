package com.agentflow.workflow.application;

import com.agentflow.workflow.api.WorkflowRequest;
import com.agentflow.workflow.api.WorkflowResponse;
import com.agentflow.workflow.api.WorkflowStepRequest;
import com.agentflow.workflow.api.WorkflowStepResponse;
import com.agentflow.workflow.domain.Workflow;
import com.agentflow.workflow.domain.WorkflowStep;
import com.agentflow.workflow.infrastructure.WorkflowRepository;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class WorkflowService {

    private final WorkflowRepository workflowRepository;
    private final WorkflowGraphValidator graphValidator = new WorkflowGraphValidator();

    public WorkflowService(WorkflowRepository workflowRepository) {
        this.workflowRepository = workflowRepository;
    }

    public WorkflowResponse create(WorkflowRequest request) {
        graphValidator.validate(request.steps());
        Workflow workflow = new Workflow(request.name().trim(), request.description());
        workflow.replaceSteps(toSteps(request.steps()));
        return toResponse(workflowRepository.save(workflow));
    }

    @Transactional(readOnly = true)
    public List<WorkflowResponse> findAll() {
        return workflowRepository.findAll(Sort.by(Sort.Direction.DESC, "updatedAt"))
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public WorkflowResponse findById(UUID id) {
        return toResponse(getWorkflow(id));
    }

    public WorkflowResponse update(UUID id, WorkflowRequest request) {
        graphValidator.validate(request.steps());
        Workflow workflow = getWorkflow(id);
        workflow.updateDetails(request.name().trim(), request.description());
        workflow.replaceSteps(toSteps(request.steps()));
        return toResponse(workflowRepository.save(workflow));
    }

    public void delete(UUID id) {
        workflowRepository.delete(getWorkflow(id));
    }

    private Workflow getWorkflow(UUID id) {
        return workflowRepository.findById(id).orElseThrow(() -> new WorkflowNotFoundException(id));
    }

    private List<WorkflowStep> toSteps(List<WorkflowStepRequest> requests) {
        if (requests == null) {
            return List.of();
        }
        return requests.stream()
                .sorted(Comparator.comparing(WorkflowStepRequest::position))
                .map(step -> new WorkflowStep(
                        step.name().trim(),
                        step.type().trim().toUpperCase(),
                        step.description(),
                        step.position(),
                        step.configurationJson(),
                        step.dependsOn()))
                .toList();
    }

    private WorkflowResponse toResponse(Workflow workflow) {
        List<WorkflowStepResponse> steps = workflow.getSteps().stream()
                .map(step -> new WorkflowStepResponse(
                        step.getId(),
                        step.getName(),
                        step.getType(),
                        step.getDescription(),
                        step.getPosition(),
                        step.getConfigurationJson(),
                        step.getDependsOn()))
                .toList();

        return new WorkflowResponse(
                workflow.getId(),
                workflow.getName(),
                workflow.getDescription(),
                workflow.getStatus(),
                workflow.getCreatedAt(),
                workflow.getUpdatedAt(),
                steps);
    }
}
