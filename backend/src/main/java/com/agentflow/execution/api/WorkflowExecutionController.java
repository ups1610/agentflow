package com.agentflow.execution.api;

import com.agentflow.execution.application.WorkflowExecutionService;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class WorkflowExecutionController {
    private final WorkflowExecutionService executionService;
    public WorkflowExecutionController(WorkflowExecutionService executionService) { this.executionService = executionService; }
    @PostMapping("/workflows/{workflowId}/executions")
    public ResponseEntity<WorkflowExecutionResponse> execute(@PathVariable @NotNull UUID workflowId,
            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        if (key != null && (key.isBlank() || key.length() > 128))
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Idempotency-Key must contain 1 to 128 characters.");
        WorkflowExecutionResponse response = executionService.execute(workflowId, key);
        return ResponseEntity.created(URI.create("/api/v1/executions/" + response.id())).body(response);
    }
    @PostMapping("/executions/{executionId}/cancel")
    public WorkflowExecutionResponse cancel(@PathVariable UUID executionId) { return executionService.cancel(executionId); }
    @GetMapping("/executions/{executionId}")
    public WorkflowExecutionResponse findById(@PathVariable UUID executionId) { return executionService.findById(executionId); }
    @GetMapping("/workflows/{workflowId}/executions")
    public List<WorkflowExecutionResponse> findByWorkflowId(@PathVariable UUID workflowId) { return executionService.findByWorkflowId(workflowId); }
}
