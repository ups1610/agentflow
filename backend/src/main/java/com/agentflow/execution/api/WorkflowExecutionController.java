package com.agentflow.execution.api;

import com.agentflow.execution.application.WorkflowExecutionService;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
public class WorkflowExecutionController {

    private final WorkflowExecutionService executionService;

    public WorkflowExecutionController(WorkflowExecutionService executionService) {
        this.executionService = executionService;
    }

    @PostMapping("/workflows/{workflowId}/executions")
    public ResponseEntity<WorkflowExecutionResponse> execute(
            @PathVariable @NotNull UUID workflowId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        if (idempotencyKey != null && (idempotencyKey.isBlank() || idempotencyKey.length() > 128)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Idempotency-Key must contain 1 to 128 characters.");
        }
        WorkflowExecutionResponse response = executionService.execute(workflowId, idempotencyKey);
        return ResponseEntity.created(URI.create("/api/v1/executions/" + response.id())).body(response);
    }

    @GetMapping("/executions/{executionId}")
    public WorkflowExecutionResponse findById(@PathVariable UUID executionId) {
        return executionService.findById(executionId);
    }

    @GetMapping("/workflows/{workflowId}/executions")
    public List<WorkflowExecutionResponse> findByWorkflowId(@PathVariable UUID workflowId) {
        return executionService.findByWorkflowId(workflowId);
    }
}
