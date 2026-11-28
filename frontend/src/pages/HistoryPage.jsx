import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { useApi } from '../lib/useApi.js';

export default function HistoryPage() {
  const api = useApi();
  const [items, setItems] = useState(null);
  const [error, setError] = useState(null);

  useEffect(() => { api.conversations().then(setItems).catch((e) => setError(e.message)); }, [api]);

  async function remove(id) {
    if (!confirm('Delete this conversation permanently?')) return;
    try {
      await api.deleteConversation(id);
      setItems((list) => list.filter((c) => c.id !== id));
    } catch (e) { setError(e.message); }
  }

  return (
    <div className="page">
      <h2>Your conversations</h2>
      <p className="muted small">Stored encrypted. Only you can see them. Delete any time.</p>
      {error && <p className="error">{error}</p>}
      {items === null && !error && <p className="muted">Loading…</p>}
      {items?.length === 0 && <p className="muted">No saved conversations yet. <Link to="/">Ask a question</Link>.</p>}
      <ul className="list">
        {items?.map((c) => (
          <li key={c.id} className="list-item">
            <Link to={`/c/${c.id}`}>
              <strong>{c.title}</strong>
              <span className="small muted">{c.legalArea || 'general'} · {new Date(c.updatedAt).toLocaleString()}</span>
            </Link>
            <button className="btn ghost small" onClick={() => remove(c.id)} aria-label="Delete conversation">Delete</button>
          </li>
        ))}
      </ul>
    </div>
  );
}
