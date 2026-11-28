import { useEffect, useState } from 'react';
import { useApi } from '../lib/useApi.js';

function Provision({ p }) {
  const [open, setOpen] = useState(false);
  return (
    <article className="law">
      <header>
        <div>
          <div className="law-cite">{p.act} — <strong>{p.section}</strong></div>
          <div className="law-title">{p.title}</div>
        </div>
      </header>
      <p>{p.text}</p>
      {p.consequence && <p className="small"><strong>Penalty / relief:</strong> {p.consequence}</p>}
      {p.annotation && (
        <>
          <button className="linkish" onClick={() => setOpen((o) => !o)} aria-expanded={open}>{open ? '▾' : '▸'} Annotation</button>
          {open && <p className="annotation">{p.annotation}</p>}
        </>
      )}
      {p.sourceUrl && <a className="small" href={p.sourceUrl} target="_blank" rel="noopener noreferrer">Official source ↗</a>}
    </article>
  );
}

export default function KnowledgePage() {
  const api = useApi();
  const [areas, setAreas] = useState([]);
  const [selected, setSelected] = useState(null);
  const [detail, setDetail] = useState(null);
  const [q, setQ] = useState('');
  const [results, setResults] = useState(null);
  const [error, setError] = useState(null);

  useEffect(() => { api.areas().then(setAreas).catch((e) => setError(e.message)); }, [api]);
  useEffect(() => {
    if (!selected) return;
    setDetail(null);
    api.area(selected).then(setDetail).catch((e) => setError(e.message));
  }, [selected, api]);

  async function search(e) {
    e.preventDefault();
    if (q.trim().length < 2) return;
    setSelected(null);
    try { setResults(await api.searchKb(q.trim())); } catch (err) { setError(err.message); }
  }

  return (
    <div className="page kb">
      <h2>Legal knowledge base</h2>
      <p className="muted">Curated provisions of Indian law with plain-language explanations and annotations. This is what the assistant retrieves from.</p>
      <form onSubmit={search} className="inline-form">
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search e.g. 'cheque bounce', 'FIR refused', 'gratuity'" aria-label="Search the law" />
        <button className="btn primary" type="submit">Search</button>
      </form>
      {error && <p className="error">{error}</p>}

      <div className="area-grid">
        {areas.map((a) => (
          <button key={a.id} className={`area-card ${selected === a.id ? 'on' : ''}`} onClick={() => { setResults(null); setSelected(a.id); }}>
            <strong>{a.name}</strong>
            <span className="small muted">{a.description}</span>
          </button>
        ))}
      </div>

      {results && (
        <section>
          <h3>Results for “{q}”</h3>
          {results.length === 0 && <p className="muted">No matching provisions.</p>}
          {results.map((r) => <Provision key={r.provision.id} p={r.provision} />)}
        </section>
      )}

      {detail && (
        <section>
          <h3>{detail.area.name}</h3>
          {detail.provisions.map((p) => <Provision key={p.id} p={p} />)}
          {detail.procedure && (
            <div className="procedure">
              <h4>Standard procedure</h4>
              <ol className="steps">
                {detail.procedure.steps.map((s) => <li key={s.title}><div className="step-title">{s.title}</div><div>{s.details}</div></li>)}
              </ol>
              <h4>Documents</h4>
              <ul>{detail.procedure.documents.map((d) => <li key={d.name}><strong>{d.name}</strong> — {d.why}</li>)}</ul>
              <h4>Where to go</h4>
              <ul>{detail.procedure.authorities.map((a) => <li key={a}>{a}</li>)}</ul>
              <h4>Time limits</h4>
              <ul>{detail.procedure.timelines.map((x) => <li key={x}>{x}</li>)}</ul>
              <h4>Helplines</h4>
              <ul>{detail.procedure.helplines.map((h) => (
                <li key={h.name}>{h.name} {h.number && <a href={`tel:${h.number}`}>{h.number}</a>} {h.url && <a href={h.url} target="_blank" rel="noopener noreferrer">↗</a>}</li>
              ))}</ul>
            </div>
          )}
        </section>
      )}
    </div>
  );
}
