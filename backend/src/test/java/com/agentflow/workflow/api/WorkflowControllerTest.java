package com.agentflow.workflow.api;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.agentflow.workflow.domain.Workflow;
import com.agentflow.workflow.infrastructure.WorkflowRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class WorkflowControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private WorkflowRepository workflowRepository;

    @BeforeEach
    void cleanDatabase() {
        workflowRepository.deleteAll();
    }

    @Test
    void createsAndRetrievesWorkflow() throws Exception {
        String request = """
                {
                  "name": "Summarize support tickets",
                  "description": "Daily support summary",
                  "steps": [
                    {
                      "name": "Load tickets",
                      "type": "tool",
                      "position": 0,
                      "configurationJson": "{\\"source\\":\\"tickets\\"}"
                    }
                  ]
                }
                """;

        String response = mockMvc.perform(post("/api/v1/workflows")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Summarize support tickets"))
                .andExpect(jsonPath("$.steps", hasSize(1)))
                .andReturn().getResponse().getContentAsString();

        String id = com.fasterxml.jackson.databind.json.JsonMapper.builder().build()
                .readTree(response).get("id").asText();

        mockMvc.perform(get("/api/v1/workflows/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].type").value("TOOL"));
    }


    @Test
    void acceptsDependenciesForAnAcyclicWorkflow() throws Exception {
        mockMvc.perform(post("/api/v1/workflows")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Parallel workflow",
                                  "steps": [
                                    {"name": "Start", "type": "MOCK", "position": 0},
                                    {"name": "Branch A", "type": "MOCK", "position": 1, "dependsOn": [0]},
                                    {"name": "Branch B", "type": "MOCK", "position": 2, "dependsOn": [0]},
                                    {"name": "Join", "type": "MOCK", "position": 3, "dependsOn": [1, 2]}
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.steps[3].dependsOn", hasSize(2)))
                .andExpect(jsonPath("$.steps[3].dependsOn[0]").value(1))
                .andExpect(jsonPath("$.steps[3].dependsOn[1]").value(2));
    }

    @Test
    void rejectsCyclicWorkflowDependencies() throws Exception {
        mockMvc.perform(post("/api/v1/workflows")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Cyclic workflow",
                                  "steps": [
                                    {"name": "A", "type": "MOCK", "position": 0, "dependsOn": [2]},
                                    {"name": "B", "type": "MOCK", "position": 1, "dependsOn": [0]},
                                    {"name": "C", "type": "MOCK", "position": 2, "dependsOn": [1]}
                                  ]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid workflow graph"));
    }

    @Test
    void rejectsBlankWorkflowName() throws Exception {
        String invalidRequest = """
                {
                  "name": "  ",
                  "steps": []
                }
                """;

        mockMvc.perform(post("/api/v1/workflows")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidRequest))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Request validation failed"));
    }

    @Test
    void returnsNotFoundForUnknownWorkflow() throws Exception {
        mockMvc.perform(get("/api/v1/workflows/" + UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    @Test
    void updatesAndDeletesWorkflow() throws Exception {
        Workflow workflow = workflowRepository.save(new Workflow("Old name", "Old description"));
        String id = workflow.getId().toString();

        mockMvc.perform(put("/api/v1/workflows/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Updated workflow",
                                  "description": "Updated",
                                  "steps": []
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated workflow"));

        mockMvc.perform(delete("/api/v1/workflows/" + id))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/workflows/" + id))
                .andExpect(status().isNotFound());
    }
}
