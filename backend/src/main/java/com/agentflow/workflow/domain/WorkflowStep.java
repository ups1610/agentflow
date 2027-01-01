package com.agentflow.workflow.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "workflow_steps")
public class WorkflowStep {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workflow_id", nullable = false)
    private Workflow workflow;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(nullable = false, length = 40)
    private String type;

    @Column(length = 1000)
    private String description;

    @Column(nullable = false)
    private Integer position;

    @Column(length = 4000)
    private String configurationJson;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "workflow_step_dependencies",
            joinColumns = @JoinColumn(name = "workflow_step_id"))
    @Column(name = "depends_on_position", nullable = false)
    @OrderColumn(name = "dependency_order")
    private List<Integer> dependsOn = new ArrayList<>();

    protected WorkflowStep() {
    }

    public WorkflowStep(String name, String type, String description, Integer position, String configurationJson) {
        this(name, type, description, position, configurationJson, List.of());
    }

    public WorkflowStep(String name, String type, String description, Integer position,
            String configurationJson, List<Integer> dependsOn) {
        this.name = name;
        this.type = type;
        this.description = description;
        this.position = position;
        this.configurationJson = configurationJson;
        this.dependsOn = dependsOn == null ? new ArrayList<>() : new ArrayList<>(dependsOn);
    }

    void setWorkflow(Workflow workflow) {
        this.workflow = workflow;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getType() { return type; }
    public String getDescription() { return description; }
    public Integer getPosition() { return position; }
    public String getConfigurationJson() { return configurationJson; }
    public List<Integer> getDependsOn() { return List.copyOf(dependsOn); }
}
