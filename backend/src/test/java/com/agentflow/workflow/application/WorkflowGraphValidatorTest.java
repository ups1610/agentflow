package com.agentflow.workflow.application;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentflow.workflow.api.WorkflowStepRequest;
import java.util.List;
import org.junit.jupiter.api.Test;

class WorkflowGraphValidatorTest {

    private final WorkflowGraphValidator validator = new WorkflowGraphValidator();

    @Test
    void acceptsLinearAndParallelAcyclicGraphs() {
        List<WorkflowStepRequest> steps = List.of(
                step(0, List.of()),
                step(1, List.of(0)),
                step(2, List.of(0)),
                step(3, List.of(1, 2)));

        assertThatCode(() -> validator.validate(steps)).doesNotThrowAnyException();
    }

    @Test
    void rejectsDuplicatePositions() {
        assertThatThrownBy(() -> validator.validate(List.of(step(0, List.of()), step(0, List.of()))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("positions must be unique");
    }

    @Test
    void rejectsUnknownDependencies() {
        assertThatThrownBy(() -> validator.validate(List.of(step(0, List.of(9)))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown dependency position 9");
    }

    @Test
    void rejectsSelfDependencies() {
        assertThatThrownBy(() -> validator.validate(List.of(step(0, List.of(0)))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot depend on itself");
    }

    @Test
    void rejectsCycles() {
        assertThatThrownBy(() -> validator.validate(List.of(
                step(0, List.of(2)),
                step(1, List.of(0)),
                step(2, List.of(1)))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("contain a cycle");
    }

    @Test
    void rejectsDuplicateDependencyEntries() {
        assertThatThrownBy(() -> validator.validate(List.of(
                step(0, List.of()),
                step(1, List.of(0, 0)))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate dependency");
    }

    private WorkflowStepRequest step(int position, List<Integer> dependsOn) {
        return new WorkflowStepRequest("Step " + position, "MOCK", null, position, "{}", dependsOn);
    }
}
