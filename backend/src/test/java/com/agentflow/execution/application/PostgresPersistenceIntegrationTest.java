package com.agentflow.execution.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentflow.execution.domain.ExecutionStatus;
import com.agentflow.execution.infrastructure.WorkflowExecutionRepository;
import com.agentflow.workflow.domain.Workflow;
import com.agentflow.workflow.domain.WorkflowStep;
import com.agentflow.workflow.infrastructure.WorkflowRepository;
import java.time.Duration;
import java.util.UUID;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class PostgresPersistenceIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("agentflow_test")
            .withUsername("agentflow")
            .withPassword("agentflow");

    @DynamicPropertySource
    static void configurePostgres(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        registry.add("spring.h2.console.enabled", () -> "false");
    }

    @Autowired private WorkflowRepository workflowRepository;
    @Autowired private WorkflowExecutionService executionService;
    @Autowired private WorkflowExecutionRepository executionRepository;

    @Test
    void persistsWorkflowAndExecutionLifecycleInPostgres() {
        Workflow workflow = new Workflow("Postgres integration " + UUID.randomUUID(), "PostgreSQL persistence test");
        workflow.addStep(new WorkflowStep("Persisted step", "MOCK", "Verify persistence", 0, "{}"));
        workflow = workflowRepository.saveAndFlush(workflow);

        var accepted = executionService.execute(workflow.getId());
        assertThat(accepted.id()).isNotNull();
        UUID executionId = accepted.id();

        Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            var persisted = executionRepository.findById(executionId).orElseThrow();
            assertThat(persisted.getStatus()).isEqualTo(ExecutionStatus.COMPLETED);
        });
        assertThat(workflowRepository.findById(workflow.getId())).isPresent();
    }
}
