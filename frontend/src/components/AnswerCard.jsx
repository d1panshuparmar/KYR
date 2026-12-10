import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { PLACE_TYPES, T } from '../lib/constants.js';

function Section({ title, icon, children, tone }) {
  return (
    <section className={`ans-section ${tone || ''}`}>
      <h4><span aria-hidden="true">{icon}</span> {title}</h4>
      {children}
    </section>
  );
}

function LawCard({ law, citation, t }) {
  const [open, setOpen] = useState(false);
  const verified = citation ? citation.verified : law.provisionId !== 'external';
  return (
    <article className="law">
      <header>
        <div>
          <div className="law-cite">{law.act} — <strong>{law.section}</strong></div>
          <div className="law-title">{law.title}</div>
        </div>
        <span className={`badge ${verified ? 'ok' : 'warn'}`} title={verified ? t.verified : t.unverified}>
          {verified ? '✓ ' + t.verified : '⚠ ' + t.unverified}
        </span>
      </header>
      <p>{law.explanation}</p>
      {law.howItApplies && <p className="applies"><strong>{t.applies}:</strong> {law.howItApplies}</p>}
      {law.annotation && (
        <>
          <button className="linkish" onClick={() => setOpen((o) => !o)} aria-expanded={open}>
            {open ? '▾' : '▸'} {t.annotation}
          </button>
          {open && <p className="annotation">{law.annotation}</p>}
        </>
      )}
      {citation?.sourceUrl && (
        <a className="small" href={citation.sourceUrl} target="_blank" rel="noopener noreferrer">Read the bare act ↗</a>
      )}
    </article>
  );
}

export default function AnswerCard({ response, answer: answerProp, language = 'en', onAsk, speech, id }) {
  const answer = response?.answer || answerProp;
  const navigate = useNavigate();
  const t = T[language] || T.en;
  const [checked, setChecked] = useState({});
  if (!answer) return null;

  const citationFor = (law) => response?.citations?.find((c) => c.provisionId === law.provisionId && c.verified)
    || response?.citations?.find((c) => c.section === law.section);
  const places = (answer.placesToVisit || []).filter((p) => PLACE_TYPES[p]);

  return (
    <div className="answer">
      <div className="answer-head">
        {answer.legalAreaName && <span className="area-chip">{answer.legalAreaName}</span>}
        {response?.mode === 'ai' && <span className="badge ok" title="Gemma generated this answer using retrieved knowledge-base context">LLM + knowledge base</span>}
        {response?.classifier?.length > 0 && (
          <span className="muted small">
            Classifier: {response.classifier.map((c) => `${c.name} ${Math.round(c.confidence * 100)}%`).join(' · ')}
          </span>
        )}
        {speech?.supported && answer.spokenSummary && (
          <button
            className="btn ghost small"
            onClick={() => (speech.speakingId === id ? speech.cancel() : speech.speak(id, answer.spokenSummary, language))}
            aria-label="Read the summary aloud"
          >
            {speech.speakingId === id ? '■ ' + t.stop : '🔊 ' + t.speak}
          </button>
        )}
      </div>

      <Section title={t.understanding} icon="🧭">
        <p>{answer.understanding}</p>
        {answer.subIssues?.length > 0 && (
          <ul className="chips">{answer.subIssues.map((s) => <li key={s}>{s}</li>)}</ul>
        )}
      </Section>

      {answer.urgentWarnings?.length > 0 && (
        <Section title={t.warnings} icon="⏰" tone="danger">
          <ul>{answer.urgentWarnings.map((w) => <li key={w}>{w}</li>)}</ul>
        </Section>
      )}

      {answer.applicableLaws?.length > 0 && (
        <Section title={t.laws} icon="📜">
          {answer.applicableLaws.map((law, i) => (
            <LawCard key={`${law.provisionId}-${i}`} law={law} citation={citationFor(law)} t={t} />
          ))}
        </Section>
      )}

      {answer.steps?.length > 0 && (
        <Section title={t.steps} icon="🪜">
          <ol className="steps">
            {[...answer.steps].sort((a, b) => a.order - b.order).map((s, i) => (
              <li key={i}>
                <div className="step-title">{s.title}</div>
                <div>{s.details}</div>
                <div className="step-meta">
                  {s.timeline && <span>⏱ {s.timeline}</span>}
                  {s.authority && <span>🏛 {s.authority}</span>}
                </div>
              </li>
            ))}
          </ol>
        </Section>
      )}

      {answer.documents?.length > 0 && (
        <Section title={t.documents} icon="🗂️">
          <ul className="checklist">
            {answer.documents.map((d, i) => (
              <li key={i}>
                <label>
                  <input type="checkbox" checked={!!checked[i]} onChange={() => setChecked((c) => ({ ...c, [i]: !c[i] }))} />
                  <span><strong>{d.name}</strong> — {d.purpose}{d.howToObtain ? ` (${d.howToObtain})` : ''}</span>
                </label>
              </li>
            ))}
          </ul>
        </Section>
      )}

      {answer.informationNeeded?.length > 0 && (
        <Section title={t.info} icon="❓">
          <ul>{answer.informationNeeded.map((x) => <li key={x}>{x}</li>)}</ul>
        </Section>
      )}

      {answer.needsLawyer && <p className="notice strong">👩‍⚖️ {t.lawyer}</p>}

      <div className="answer-actions">
        {places.length > 0 && (
          <button className="btn" onClick={() => navigate(`/nearby?types=${places.join(',')}`)}>
            📍 {t.nearby}: {places.map((p) => (language === 'hi' ? PLACE_TYPES[p].labelHi : PLACE_TYPES[p].label)).join(', ')}
          </button>
        )}
        {response?.helplines?.map((h) => (
          h.number
            ? <a key={h.name} className="btn ghost" href={`tel:${h.number}`}>📞 {h.name}: {h.number}</a>
            : <a key={h.name} className="btn ghost" href={h.url} target="_blank" rel="noopener noreferrer">🔗 {h.name}</a>
        ))}
      </div>

      {onAsk && answer.followUpQuestions?.length > 0 && (
        <div className="followups">
          <span className="muted small">{t.followups}:</span>
          {answer.followUpQuestions.map((q) => <button key={q} className="chip-btn" onClick={() => onAsk(q)}>{q}</button>)}
        </div>
      )}

      {response?.disclaimer && <p className="disclaimer">{response.disclaimer}</p>}
    </div>
  );
}
