const milestones = [
  "Workflow definitions",
  "Execution engine",
  "Tool integrations",
  "Run observability",
];

function App() {
  return (
    <main className="shell">
      <nav className="topbar" aria-label="Main navigation">
        <a className="brand" href="/" aria-label="AgentFlow home">
          <span className="brand-mark">A</span>
          <span>AgentFlow</span>
        </a>
        <span className="status"><span className="status-dot" /> Foundation phase</span>
      </nav>

      <section className="hero">
        <p className="eyebrow">AI WORKFLOW ORCHESTRATION</p>
        <h1>Make your agents<br /><span>flow with purpose.</span></h1>
        <p className="intro">
          Design, execute, and observe tool-using AI workflows with clear
          boundaries and predictable execution.
        </p>
        <div className="hero-actions">
          <a className="primary-link" href="https://github.com/ups1610/agentflow">
            Explore the repository <span aria-hidden="true">↗</span>
          </a>
          <span className="stack-note">Java · Spring Boot · React · TypeScript</span>
        </div>
      </section>

      <section className="milestones" aria-labelledby="milestones-title">
        <div>
          <p className="eyebrow">THE BUILD PLAN</p>
          <h2 id="milestones-title">Building the foundations</h2>
        </div>
        <div className="milestone-grid">
          {milestones.map((item, index) => (
            <article className="milestone" key={item}>
              <span className="milestone-number">0{index + 1}</span>
              <h3>{item}</h3>
              <span className="planned">Planned</span>
            </article>
          ))}
        </div>
      </section>
      <footer>AgentFlow <span>— built in small, observable steps.</span></footer>
    </main>
  );
}

export default App;
