import { useCallback, useEffect, useState } from "react";
import type { FormEvent } from "react";

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080/api/v1";

type Step = {
  id?: number;
  name: string;
  type: string;
  description?: string;
  position: number;
  configurationJson?: string;
};

type Workflow = {
  id: string;
  name: string;
  description?: string;
  status: string;
  createdAt: string;
  updatedAt: string;
  steps: Step[];
};

type Execution = {
  id: string;
  workflowId: string;
  status: "PENDING" | "RUNNING" | "COMPLETED" | "FAILED";
  createdAt: string;
  startedAt?: string;
  completedAt?: string;
  errorMessage?: string;
};

async function api<T>(path: string, options?: RequestInit): Promise<T> {
  const response = await fetch(`${API_BASE}${path}`, {
    ...options,
    headers: { "Content-Type": "application/json", ...options?.headers },
  });
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    throw new Error(body?.detail ?? body?.message ?? `Request failed (${response.status})`);
  }
  if (response.status === 204) return undefined as T;
  return response.json() as Promise<T>;
}

function App() {
  const [workflows, setWorkflows] = useState<Workflow[]>([]);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [executions, setExecutions] = useState<Execution[]>([]);
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [stepName, setStepName] = useState("First step");
  const [stepType, setStepType] = useState("MOCK");
  const [showCreate, setShowCreate] = useState(false);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [running, setRunning] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const selected = workflows.find((workflow) => workflow.id === selectedId) ?? null;

  const loadWorkflows = useCallback(async () => {
    try {
      const data = await api<Workflow[]>("/workflows");
      setWorkflows(data);
      if (!selectedId && data.length) setSelectedId(data[0].id);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not load workflows");
    } finally {
      setLoading(false);
    }
  }, [selectedId]);

  const loadExecutions = useCallback(async (workflowId: string) => {
    try {
      setExecutions(await api<Execution[]>(`/workflows/${workflowId}/executions`));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not load execution history");
    }
  }, []);

  useEffect(() => { void loadWorkflows(); }, [loadWorkflows]);
  useEffect(() => {
    if (selectedId) void loadExecutions(selectedId);
    else setExecutions([]);
  }, [selectedId, loadExecutions]);

  async function createWorkflow(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSaving(true);
    setError("");
    try {
      const created = await api<Workflow>("/workflows", {
        method: "POST",
        body: JSON.stringify({
          name,
          description,
          steps: [{ name: stepName, type: stepType, description: "", position: 0, configurationJson: "{}" }],
        }),
      });
      setWorkflows((current) => [created, ...current]);
      setSelectedId(created.id);
      setName("");
      setDescription("");
      setShowCreate(false);
      setNotice("Workflow created successfully.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not create workflow");
    } finally {
      setSaving(false);
    }
  }

  async function runWorkflow() {
    if (!selected) return;
    setRunning(true);
    setError("");
    setNotice("");
    try {
      const execution = await api<Execution>(`/workflows/${selected.id}/executions`, { method: "POST" });
      setExecutions((current) => [execution, ...current]);
      setNotice("Execution request completed. Open its record below for details.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not execute workflow");
    } finally {
      setRunning(false);
    }
  }

  async function deleteWorkflow() {
    if (!selected || !window.confirm(`Delete "${selected.name}"?`)) return;
    try {
      await api<void>(`/workflows/${selected.id}`, { method: "DELETE" });
      setWorkflows((current) => current.filter((item) => item.id !== selected.id));
      setSelectedId(null);
      setExecutions([]);
      setNotice("Workflow deleted.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not delete workflow");
    }
  }

  return (
    <main className="app-shell">
      <header className="topbar">
        <a className="brand" href="/"><span className="brand-mark">A</span><span>AgentFlow</span></a>
        <div className="topbar-right"><span className="api-indicator"><i /> API workspace</span><a className="repo-link" href="https://github.com/ups1610/agentflow" target="_blank" rel="noreferrer">Repository ↗</a></div>
      </header>

      <section className="workspace-heading">
        <div><p className="eyebrow">WORKSPACE / ORCHESTRATION</p><h1>Workflow studio</h1><p className="subheading">Design workflows, trigger executions, and inspect their run history.</p></div>
        <button className="button button-primary" onClick={() => { setShowCreate((value) => !value); setError(""); }}>＋ New workflow</button>
      </section>

      {error && <div className="alert alert-error" role="alert">{error}<button onClick={() => setError("")}>Dismiss</button></div>}
      {notice && <div className="alert alert-success" role="status">{notice}<button onClick={() => setNotice("")}>Dismiss</button></div>}

      {showCreate && <section className="panel create-panel">
        <div className="panel-heading"><div><p className="eyebrow">NEW DEFINITION</p><h2>Create a workflow</h2></div><button className="icon-button" onClick={() => setShowCreate(false)} aria-label="Close">×</button></div>
        <form onSubmit={createWorkflow} className="create-form">
          <label>Workflow name<input value={name} onChange={(event) => setName(event.target.value)} placeholder="e.g. Customer support triage" maxLength={120} required /></label>
          <label>Description<textarea value={description} onChange={(event) => setDescription(event.target.value)} placeholder="What should this workflow accomplish?" rows={2} /></label>
          <div className="form-grid"><label>First step<input value={stepName} onChange={(event) => setStepName(event.target.value)} required /></label><label>Step type<select value={stepType} onChange={(event) => setStepType(event.target.value)}><option value="MOCK">Mock executor</option><option value="LLM">LLM (not implemented)</option><option value="TOOL">Tool (not implemented)</option></select></label></div>
          <div className="form-actions"><span className="muted">You can add and configure more steps in a later increment.</span><button className="button button-primary" disabled={saving}>{saving ? "Creating…" : "Create workflow"}</button></div>
        </form>
      </section>}

      <div className="workspace-grid">
        <aside className="panel workflow-panel">
          <div className="panel-heading"><div><p className="eyebrow">LIBRARY</p><h2>Your workflows <span className="count">{workflows.length}</span></h2></div><button className="icon-button" onClick={() => void loadWorkflows()} title="Refresh workflows">↻</button></div>
          {loading ? <p className="empty-state">Loading workflows…</p> : workflows.length === 0 ? <div className="empty-state"><span className="empty-icon">⌘</span><strong>No workflows yet</strong><p>Create your first workflow to get started.</p><button className="text-button" onClick={() => setShowCreate(true)}>Create workflow →</button></div> : <div className="workflow-list">
            {workflows.map((workflow) => <button key={workflow.id} className={`workflow-item ${selectedId === workflow.id ? "selected" : ""}`} onClick={() => setSelectedId(workflow.id)}>
              <span className="workflow-symbol">◈</span><span className="workflow-copy"><strong>{workflow.name}</strong><small>{workflow.steps.length} {workflow.steps.length === 1 ? "step" : "steps"} · {workflow.status}</small></span><span className="chevron">›</span>
            </button>)}
          </div>}
        </aside>

        <section className="main-column">
          {selected ? <>
            <section className="panel detail-panel">
              <div className="detail-top"><div><p className="eyebrow">WORKFLOW DEFINITION</p><h2>{selected.name}</h2><p className="description">{selected.description || "No description provided."}</p></div><span className="status-pill">{selected.status}</span></div>
              <div className="detail-meta"><span><b>{selected.steps.length}</b> steps</span><span>Updated {new Date(selected.updatedAt).toLocaleString()}</span></div>
              <div className="steps-heading"><h3>Workflow steps</h3><span className="muted">Execution order</span></div>
              {selected.steps.length ? <div className="steps-list">{[...selected.steps].sort((a, b) => a.position - b.position).map((step, index) => <div className="step-row" key={step.id ?? step.position}><span className="step-index">{String(index + 1).padStart(2, "0")}</span><span className="step-content"><strong>{step.name}</strong><small>{step.description || "No step description"}</small></span><span className="type-tag">{step.type}</span></div>)}</div> : <p className="empty-inline">This workflow has no steps.</p>}
              <div className="detail-actions"><button className="button button-primary" onClick={() => void runWorkflow()} disabled={running || selected.steps.length === 0}>{running ? "Starting…" : "▶ Run workflow"}</button><button className="button button-quiet danger" onClick={() => void deleteWorkflow()}>Delete</button></div>
              <p className="execution-note">Current execution endpoint validates and records the run lifecycle. Step-by-step execution is the next backend increment.</p>
            </section>

            <section className="panel history-panel">
              <div className="panel-heading"><div><p className="eyebrow">OBSERVABILITY</p><h2>Execution history</h2></div><button className="icon-button" onClick={() => void loadExecutions(selected.id)} title="Refresh history">↻</button></div>
              {executions.length === 0 ? <p className="empty-state">No executions yet. Run this workflow to create the first record.</p> : <div className="execution-list">{executions.map((execution) => <article className="execution-row" key={execution.id}><span className={`execution-dot ${execution.status.toLowerCase()}`} /><div className="execution-copy"><strong>{execution.status}</strong><small>{new Date(execution.createdAt).toLocaleString()}</small><small className="execution-id">{execution.id}</small></div><span className={`execution-status ${execution.status.toLowerCase()}`}>{execution.status}</span></article>)}</div>}
            </section>
          </> : <section className="panel welcome-panel"><span className="empty-icon">◈</span><h2>Select a workflow</h2><p>Choose a workflow from your library or create a new one to inspect its steps and execution history.</p><button className="button button-primary" onClick={() => setShowCreate(true)}>＋ Create workflow</button></section>}
        </section>
      </div>
      <footer className="app-footer">AgentFlow <span>— build, execute, observe.</span><span className="footer-api">API: {API_BASE}</span></footer>
    </main>
  );
}

export default App;
