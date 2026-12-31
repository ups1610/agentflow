package com.agentflow.workflow.api;

import com.agentflow.workflow.application.WorkflowService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workflows")
public class WorkflowController {

    private final WorkflowService workflowService;

    public WorkflowController(WorkflowService workflowService) {
        this.workflowService = workflowService;
    }

    @PostMapping
    public ResponseEntity<WorkflowResponse> create(@Valid @RequestBody WorkflowRequest request) {
        WorkflowResponse response = workflowService.create(request);
        return ResponseEntity.created(URI.create("/api/v1/workflows/" + response.id())).body(response);
    }

    @GetMapping
    public List<WorkflowResponse> findAll() {
        return workflowService.findAll();
    }

    @GetMapping("/{workflowId}")
    public WorkflowResponse findById(@PathVariable UUID workflowId) {
        return workflowService.findById(workflowId);
    }

    @PutMapping("/{workflowId}")
    public WorkflowResponse update(
            @PathVariable UUID workflowId,
            @Valid @RequestBody WorkflowRequest request) {
        return workflowService.update(workflowId, request);
    }

    @DeleteMapping("/{workflowId}")
    public ResponseEntity<Void> delete(@PathVariable UUID workflowId) {
        workflowService.delete(workflowId);
        return ResponseEntity.noContent().build();
    }
}
