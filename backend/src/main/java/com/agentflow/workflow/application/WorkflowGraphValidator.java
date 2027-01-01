package com.agentflow.workflow.application;

import com.agentflow.workflow.api.WorkflowStepRequest;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validates that step positions form a directed acyclic graph.
 * Dependencies refer to other steps by their position within the workflow.
 */
public class WorkflowGraphValidator {

    public void validate(List<WorkflowStepRequest> steps) {
        if (steps == null || steps.isEmpty()) {
            return;
        }

        Map<Integer, WorkflowStepRequest> byPosition = new HashMap<>();
        for (WorkflowStepRequest step : steps) {
            if (byPosition.putIfAbsent(step.position(), step) != null) {
                throw new IllegalArgumentException("Workflow step positions must be unique: " + step.position());
            }
        }

        Map<Integer, Integer> inDegree = new HashMap<>();
        Map<Integer, Set<Integer>> dependents = new HashMap<>();
        byPosition.keySet().forEach(position -> {
            inDegree.put(position, 0);
            dependents.put(position, new HashSet<>());
        });

        for (WorkflowStepRequest step : steps) {
            List<Integer> dependencies = step.dependsOn() == null ? List.of() : step.dependsOn();
            Set<Integer> uniqueDependencies = new HashSet<>();
            for (Integer dependency : dependencies) {
                if (!uniqueDependencies.add(dependency)) {
                    throw new IllegalArgumentException("Duplicate dependency " + dependency
                            + " for step at position " + step.position());
                }
                if (dependency.equals(step.position())) {
                    throw new IllegalArgumentException("A workflow step cannot depend on itself: " + step.position());
                }
                if (!byPosition.containsKey(dependency)) {
                    throw new IllegalArgumentException("Unknown dependency position " + dependency
                            + " for step at position " + step.position());
                }
                inDegree.compute(step.position(), (key, value) -> value + 1);
                dependents.get(dependency).add(step.position());
            }
        }

        ArrayDeque<Integer> ready = new ArrayDeque<>();
        inDegree.forEach((position, degree) -> {
            if (degree == 0) ready.add(position);
        });

        int visited = 0;
        while (!ready.isEmpty()) {
            Integer position = ready.removeFirst();
            visited++;
            for (Integer dependent : dependents.get(position)) {
                int remaining = inDegree.compute(dependent, (key, value) -> value - 1);
                if (remaining == 0) ready.addLast(dependent);
            }
        }

        if (visited != steps.size()) {
            throw new IllegalArgumentException("Workflow dependencies contain a cycle.");
        }
    }
}
