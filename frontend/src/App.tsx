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

type StepRun = {
  id: number;
  stepName: string;
  stepType: string;
  position: number;
  status: "PENDING" | "RUNNING" | "SUCCEEDED" | "FAILED" | "CANCELLED";
  attemptNumber: number;
  output?: string;
  errorMessage?: string;
  startedAt?: string;
  completedAt?: string;
};

type Execution = {
  id: string;
  workflowId: string;
  status: "PENDING" | "RUNNING" | "COMPLETED" | "FAILED" | "CANCELLED";
  createdAt: string;
  startedAt?: string;
  completedAt?: string;
  errorMessage?: string;
  steps: StepRun[];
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
  const [view, setView] = useState<"landing" | "studio">("landing");
  const [workflows, setWorkflows] = useState<Workflow[]>([]);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [executions, setExecutions] = useState<Execution[]>([]);
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [draftSteps, setDraftSteps] = useState<Step[]>([
    { name: "Receive request", type: "MOCK", description: "Start the workflow", position: 0, configurationJson: "{}" },
  ]);
  const [editing, setEditing] = useState(false);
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
    const current = workflows.find((workflow) => workflow.id === selectedId);
    setDraftSteps(current ? [...current.steps].sort((a, b) => a.position - b.position).map((step, index) => ({ ...step, position: index })) : []);
    setEditing(false);
  }, [selectedId, loadExecutions]);

  useEffect(() => {
    const hasActiveRun = executions.some((execution) => execution.status === "PENDING" || execution.status === "RUNNING");
    if (!selectedId || !hasActiveRun) return;
    const timer = window.setInterval(() => { void loadExecutions(selectedId); }, 1000);
    return () => window.clearInterval(timer);
  }, [executions, selectedId, loadExecutions]);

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
          steps: draftSteps.map((step, position) => ({ ...step, position })),
        }),
      });
      setWorkflows((current) => [created, ...current]);
      setSelectedId(created.id);
      setName("");
      setDescription("");
      setDraftSteps([{ name: "Receive request", type: "MOCK", description: "Start the workflow", position: 0, configurationJson: "{}" }]);
      setShowCreate(false);
      setNotice("Workflow created successfully.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not create workflow");
    } finally {
      setSaving(false);
    }
  }

  function updateDraftStep(index: number, patch: Partial<Step>) {
    setDraftSteps((current) => current.map((step, stepIndex) => stepIndex === index ? { ...step, ...patch } : step));
  }

  function addDraftStep() {
    setDraftSteps((current) => [...current, {
      name: `Step ${current.length + 1}`, type: "MOCK", description: "", position: current.length, configurationJson: "{}",
    }]);
  }

  function removeDraftStep(index: number) {
    setDraftSteps((current) => current.filter((_, stepIndex) => stepIndex !== index)
      .map((step, position) => ({ ...step, position })));
  }

  function moveDraftStep(index: number, direction: -1 | 1) {
    setDraftSteps((current) => {
      const target = index + direction;
      if (target < 0 || target >= current.length) return current;
      const next = [...current];
      [next[index], next[target]] = [next[target], next[index]];
      return next.map((step, position) => ({ ...step, position }));
    });
  }

  async function saveWorkflowSteps() {
    if (!selected) return;
    setSaving(true);
    setError("");
    try {
      const updated = await api<Workflow>(`/workflows/${selected.id}`, {
        method: "PUT",
        body: JSON.stringify({
          name: selected.name,
          description: selected.description ?? "",
          steps: draftSteps.map((step, position) => ({ ...step, position })),
        }),
      });
      setWorkflows((current) => current.map((item) => item.id === updated.id ? updated : item));
      setDraftSteps(updated.steps);
      setEditing(false);
      setNotice("Workflow definition saved.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not save workflow");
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
      setNotice("Workflow queued. Live execution status will refresh automatically.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not execute workflow");
    } finally {
      setRunning(false);
    }
  }

  async function cancelExecution(executionId: string) {
    setError("");
    setNotice("");
    try {
      const result = await api<Execution>(`/executions/${executionId}/cancel`, { method: "POST" });
      setExecutions((current) => current.map((execution) =>
        execution.id === result.id ? result : execution
      ));
      if (selectedId) await loadExecutions(selectedId);

      if (result.status === "CANCELLED") {
        setNotice("Execution cancelled successfully.");
      } else if (result.status === "COMPLETED") {
        setNotice("This execution completed before cancellation could be applied.");
      } else if (result.status === "FAILED") {
        setNotice("This execution had already failed; no cancellation was applied.");
      } else {
        setNotice(`Cancellation could not be confirmed. Current status: ${result.status}.`);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not cancel execution");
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

  if (view === "landing") {
    return (
      <main className="landing-shell">
        <nav className="landing-nav">
          <a className="brand" href="#home"><span className="brand-mark">A</span><span>AgentFlow</span></a>
          <div className="landing-nav-links"><a href="#platform">Platform</a><a href="#how-it-works">How it works</a><a href="https://github.com/ups1610/agentflow" target="_blank" rel="noreferrer">GitHub ↗</a><button className="button button-primary" onClick={() => setView("studio")}>Open studio <span>↗</span></button></div>
        </nav>
        <section className="landing-hero" id="home">
          <div className="hero-copy">
            <div className="hero-kicker"><span className="hero-kicker-dot" /> THE OPEN WORKFLOW LAYER FOR AI AGENTS</div>
            <h1>Give your AI agents<br /><em>a sense of direction.</em></h1>
            <p className="landing-intro">Design, orchestrate, and observe tool-using AI workflows. Turn disconnected agent steps into reliable, inspectable systems.</p>
            <div className="landing-actions"><button className="button button-primary button-large" onClick={() => setView("studio")}>Explore the studio <span>↗</span></button><a className="secondary-link" href="https://github.com/ups1610/agentflow" target="_blank" rel="noreferrer">Explore the codebase <span>↗</span></a></div>
            <div className="hero-proof"><span><i /> Java + Spring Boot</span><span><i /> React + TypeScript</span><span><i /> Observable execution</span></div>
          </div>
          <div className="hero-visual" aria-label="Illustration of an AI workflow">
            <div className="visual-orbit orbit-one" /><div className="visual-orbit orbit-two" />
            <div className="visual-label label-top">WORKFLOW / 001 <span>● LIVE MAP</span></div>
            <div className="visual-node node-trigger"><span className="node-icon">↳</span><div><b>Incoming request</b><small>Trigger · event</small></div><span className="node-check">✓</span></div>
            <div className="visual-connector connector-one"><i /></div>
            <div className="visual-node node-agent"><span className="node-icon">✳</span><div><b>Reasoning agent</b><small>Agent · decision</small></div><span className="node-check">✓</span></div>
            <div className="visual-connector connector-two"><i /></div>
            <div className="visual-node node-tool"><span className="node-icon">⌘</span><div><b>Execute a tool</b><small>Tool · action</small></div><span className="node-check">✓</span></div>
            <div className="visual-status"><span className="status-pulse" /> Execution trace <b>All systems ready</b></div>
            <div className="visual-corner corner-a">AF / 01</div><div className="visual-corner corner-b">CONTROL THE FLOW</div>
          </div>
        </section>
        <section className="landing-strip"><span>BUILT FOR THE FULL AGENT LIFECYCLE</span><b>DEFINE</b><i>→</i><b>ORCHESTRATE</b><i>→</i><b>EXECUTE</b><i>→</i><b>OBSERVE</b></section>
        <section className="landing-features" id="platform">
          <div className="section-intro"><p className="eyebrow">WHY AGENTFLOW</p><h2>From agent experiments<br />to engineered workflows.</h2><p>Make every step explicit. Keep execution predictable. Understand what happened when a run finishes.</p></div>
          <div className="feature-grid">
            <article className="feature-card"><span className="feature-icon">⌘</span><small>01 / DESIGN</small><h3>Workflows with structure</h3><p>Define reusable workflows and ordered steps instead of hiding control flow inside prompts.</p></article>
            <article className="feature-card"><span className="feature-icon">↗</span><small>02 / EXECUTION</small><h3>Predictable orchestration</h3><p>Run steps through replaceable executor strategies with explicit success and failure states.</p></article>
            <article className="feature-card"><span className="feature-icon">◷</span><small>03 / OBSERVABILITY</small><h3>See what really happened</h3><p>Inspect execution history, step outcomes, outputs, and errors in one place.</p></article>
          </div>
        </section>
        <section className="landing-cta" id="how-it-works"><div><p className="eyebrow">READY TO BUILD?</p><h2>Your next agent workflow<br />starts with a clear flow.</h2></div><button className="button button-primary button-large" onClick={() => setView("studio")}>Launch workflow studio ↗</button></section>
        <footer className="landing-footer"><span className="brand"><span className="brand-mark">A</span> AgentFlow</span><span>Open foundations for reliable AI orchestration.</span><a href="https://github.com/ups1610/agentflow" target="_blank" rel="noreferrer">View on GitHub ↗</a></footer>
      </main>
    );
  }

  return (
    <main className="app-shell">
      <header className="topbar">
        <a className="brand" href="#home" onClick={(event) => { event.preventDefault(); setView("landing"); }}><span className="brand-mark">A</span><span>AgentFlow</span></a>
        <div className="topbar-right"><span className="api-indicator"><i /> API workspace</span><button className="repo-link nav-text-button" onClick={() => setView("landing")}>Home</button><a className="repo-link" href="https://github.com/ups1610/agentflow" target="_blank" rel="noreferrer">Repository ↗</a></div>
      </header>

      <section className="workspace-heading">
        <div><p className="eyebrow">WORKSPACE / ORCHESTRATION</p><h1>Workflow studio</h1><p className="subheading">Design workflows, trigger executions, and inspect their run history.</p></div>
        <button className="button button-primary" onClick={() => { setShowCreate((value) => !value); setDraftSteps([{ name: "Receive request", type: "MOCK", description: "Start the workflow", position: 0, configurationJson: "{}" }]); setError(""); }}>＋ New workflow</button>
      </section>

      {error && <div className="alert alert-error" role="alert">{error}<button onClick={() => setError("")}>Dismiss</button></div>}
      {notice && <div className="alert alert-success" role="status">{notice}<button onClick={() => setNotice("")}>Dismiss</button></div>}

      {showCreate && <section className="panel create-panel">
        <div className="panel-heading"><div><p className="eyebrow">NEW DEFINITION</p><h2>Create a workflow</h2></div><button className="icon-button" onClick={() => setShowCreate(false)} aria-label="Close">×</button></div>
        <form onSubmit={createWorkflow} className="create-form">
          <label>Workflow name<input value={name} onChange={(event) => setName(event.target.value)} placeholder="e.g. Customer support triage" maxLength={120} required /></label>
          <label>Description<textarea value={description} onChange={(event) => setDescription(event.target.value)} placeholder="What should this workflow accomplish?" rows={2} /></label>
          <div className="builder-heading"><div><h3>Build your steps</h3><p className="muted">Add, configure, and order the steps in this workflow.</p></div><button type="button" className="button button-quiet" onClick={addDraftStep}>＋ Add step</button></div>
          <div className="builder-list">{draftSteps.map((step, index) => <div className="builder-step" key={index}><div className="builder-step-top"><span className="step-index">{String(index + 1).padStart(2, "0")}</span><strong>Step configuration</strong><div className="builder-controls"><button type="button" className="icon-button" onClick={() => moveDraftStep(index, -1)} disabled={index === 0} aria-label="Move step up">↑</button><button type="button" className="icon-button" onClick={() => moveDraftStep(index, 1)} disabled={index === draftSteps.length - 1} aria-label="Move step down">↓</button><button type="button" className="icon-button remove-step" onClick={() => removeDraftStep(index)} aria-label="Remove step">×</button></div></div><div className="form-grid"><label>Step name<input value={step.name} onChange={(event) => updateDraftStep(index, { name: event.target.value })} required maxLength={80} /></label><label>Executor type<select value={step.type} onChange={(event) => updateDraftStep(index, { type: event.target.value })}><option value="MOCK">Mock executor</option><option value="LLM">LLM (planned)</option><option value="TOOL">Tool (planned)</option></select></label></div><label>Description<input value={step.description ?? ""} onChange={(event) => updateDraftStep(index, { description: event.target.value })} placeholder="What does this step do?" maxLength={1000} /></label><label>Configuration JSON<textarea value={step.configurationJson ?? "{}"} onChange={(event) => updateDraftStep(index, { configurationJson: event.target.value })} rows={2} spellCheck={false} /></label></div>)}</div>
          <div className="form-actions"><span className="muted">{draftSteps.length} configured {draftSteps.length === 1 ? "step" : "steps"}</span><button className="button button-primary" disabled={saving || !draftSteps.length}>{saving ? "Creating…" : "Create workflow"}</button></div>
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
              <div className="steps-heading"><div><h3>Workflow builder</h3><span className="muted">Arrange the execution sequence</span></div><button className="button button-quiet" onClick={() => { if (editing) setDraftSteps([...selected.steps].sort((a, b) => a.position - b.position).map((step, index) => ({ ...step, position: index }))); setEditing((value) => !value); }}>{editing ? "Cancel editing" : "Edit steps"}</button></div>
              <div className="visual-builder">
                {draftSteps.length ? draftSteps.map((step, index) => <div className="visual-step-wrap" key={step.id ?? index}><article className="visual-step-card"><span className="visual-step-number">{String(index + 1).padStart(2, "0")}</span><div className="visual-step-main">{editing ? <><input aria-label={`Step ${index + 1} name`} value={step.name} onChange={(event) => updateDraftStep(index, { name: event.target.value })} /><select aria-label={`Step ${index + 1} type`} value={step.type} onChange={(event) => updateDraftStep(index, { type: event.target.value })}><option value="MOCK">MOCK executor</option><option value="LLM">LLM (planned)</option><option value="TOOL">TOOL (planned)</option></select><input aria-label={`Step ${index + 1} description`} value={step.description ?? ""} onChange={(event) => updateDraftStep(index, { description: event.target.value })} placeholder="Step description" /><textarea aria-label={`Step ${index + 1} configuration`} rows={2} value={step.configurationJson ?? "{}"} onChange={(event) => updateDraftStep(index, { configurationJson: event.target.value })} spellCheck={false} /></> : <><strong>{step.name}</strong><small>{step.description || "No description"}</small><span className="type-tag">{step.type}</span></>}</div>{editing && <div className="visual-step-actions"><button className="icon-button" onClick={() => moveDraftStep(index, -1)} disabled={index === 0} aria-label="Move step up">↑</button><button className="icon-button" onClick={() => moveDraftStep(index, 1)} disabled={index === draftSteps.length - 1} aria-label="Move step down">↓</button><button className="icon-button remove-step" onClick={() => removeDraftStep(index)} aria-label="Remove step">×</button></div>}</article>{index < draftSteps.length - 1 && <div className="step-connector"><span>↓</span></div>}</div>) : <p className="empty-inline">Add a step to begin building this workflow.</p>}
                {editing && <button className="add-step-button" onClick={addDraftStep}>＋ Add another step</button>}
              </div>
              {editing && <div className="builder-save-row"><span className="muted">Changes are saved to the workflow definition.</span><button className="button button-primary" onClick={() => void saveWorkflowSteps()} disabled={saving || draftSteps.length === 0}>{saving ? "Saving…" : "Save workflow"}</button></div>}
              <div className="detail-actions"><button className="button button-primary" onClick={() => void runWorkflow()} disabled={running || selected.steps.length === 0}>{running ? "Starting…" : "▶ Run workflow"}</button><button className="button button-quiet danger" onClick={() => void deleteWorkflow()}>Delete</button></div>
              <p className="execution-note">Steps execute sequentially through registered executor strategies. Each result is persisted for inspection.</p>
            </section>

            <section className="panel history-panel">
              <div className="panel-heading"><div><p className="eyebrow">OBSERVABILITY</p><h2>Execution history</h2></div><button className="icon-button" onClick={() => void loadExecutions(selected.id)} title="Refresh history">↻</button></div>
              {executions.length === 0 ? <p className="empty-state">No executions yet. Run this workflow to create the first record.</p> : <div className="execution-list">{executions.map((execution) => <article className="execution-card" key={execution.id}><div className="execution-row"><span className={`execution-dot ${execution.status.toLowerCase()}`} /><div className="execution-copy"><strong>{execution.status}</strong><small>{new Date(execution.createdAt).toLocaleString()}</small><small className="execution-id">{execution.id}</small></div><span className={`execution-status ${execution.status.toLowerCase()}`}>{execution.status}</span>{(execution.status === "PENDING" || execution.status === "RUNNING") && <button className="button button-quiet danger" onClick={() => void cancelExecution(execution.id)}>Cancel</button>}</div>{execution.errorMessage && <p className="run-error">{execution.errorMessage}</p>}{execution.steps?.length > 0 && <div className="run-steps">{execution.steps.map((step) => <div className="run-step" key={step.id}><span className={`execution-dot ${step.status.toLowerCase()}`} /><div><b>{step.stepName}</b><small>{step.stepType} · attempt {step.attemptNumber} · {step.status}</small>{step.output && <code>{step.output}</code>}{step.errorMessage && <small className="run-error">{step.errorMessage}</small>}</div></div>)}</div>}</article>)}</div>}
            </section>
          </> : <section className="panel welcome-panel"><span className="empty-icon">◈</span><h2>Select a workflow</h2><p>Choose a workflow from your library or create a new one to inspect its steps and execution history.</p><button className="button button-primary" onClick={() => setShowCreate(true)}>＋ Create workflow</button></section>}
        </section>
      </div>
      <footer className="app-footer">AgentFlow <span>— build, execute, observe.</span><span className="footer-api">API: {API_BASE}</span></footer>
    </main>
  );
}

export default App;
