package com.agentflow.workflow.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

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

    protected WorkflowStep() {
    }

    public WorkflowStep(String name, String type, String description, Integer position, String configurationJson) {
        this.name = name;
        this.type = type;
        this.description = description;
        this.position = position;
        this.configurationJson = configurationJson;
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
}
