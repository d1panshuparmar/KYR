import { useEffect, useRef, useState } from 'react';
import { useApi } from '../lib/useApi.js';

const MAX = 10 * 1024 * 1024;
const ALLOWED = ['application/pdf', 'image/png', 'image/jpeg'];

export default function DocumentsPage() {
  const api = useApi();
  const [docs, setDocs] = useState(null);
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const fileRef = useRef(null);

  useEffect(() => { api.documents().then(setDocs).catch((e) => setError(e.message)); }, [api]);

  async function upload(e) {
    e.preventDefault();
    const file = fileRef.current?.files?.[0];
    if (!file) return;
    if (file.size > MAX) { setError('File is larger than 10 MB.'); return; }
    if (!ALLOWED.includes(file.type)) { setError('Only PDF, PNG and JPEG files are allowed.'); return; }
    setBusy(true); setError(null);
    try {
      const meta = await api.uploadDocument(file, note);
      setDocs((d) => [meta, ...(d || [])]);
      setNote('');
      fileRef.current.value = '';
    } catch (err) { setError(err.message); } finally { setBusy(false); }
  }

  async function download(d) {
    try {
      const res = await api.downloadDocument(d.id);
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url; a.download = d.fileName; a.click();
      setTimeout(() => URL.revokeObjectURL(url), 10000);
    } catch (err) { setError(err.message); }
  }

  async function remove(d) {
    if (!confirm(`Delete ${d.fileName}?`)) return;
    try {
      await api.deleteDocument(d.id);
      setDocs((list) => list.filter((x) => x.id !== d.id));
    } catch (err) { setError(err.message); }
  }

  return (
    <div className="page">
      <h2>Document locker</h2>
      <p className="muted">Keep private copies of notices, FIRs, receipts, agreements and other evidence. Files are stored in private cloud storage and can only be downloaded by you.</p>
      <form onSubmit={upload} className="upload">
        <input type="file" ref={fileRef} accept="application/pdf,image/png,image/jpeg" aria-label="Choose a file" />
        <input value={note} onChange={(e) => setNote(e.target.value)} maxLength={300} placeholder="Note (e.g. 'Legal notice sent 3 Jan')" aria-label="Note" />
        <button className="btn primary" disabled={busy}>{busy ? 'Uploading…' : 'Upload'}</button>
      </form>
      {error && <p className="error" role="alert">{error}</p>}
      {docs === null && !error && <p className="muted">Loading…</p>}
      {docs?.length === 0 && <p className="muted">No documents yet.</p>}
      <ul className="list">
        {docs?.map((d) => (
          <li key={d.id} className="list-item">
            <div>
              <strong>{d.fileName}</strong>
              <span className="small muted">{(d.size / 1024).toFixed(0)} KB · {new Date(d.uploadedAt).toLocaleDateString()}{d.note ? ` · ${d.note}` : ''}</span>
            </div>
            <div className="row">
              <button className="btn ghost small" onClick={() => download(d)}>Download</button>
              <button className="btn ghost small" onClick={() => remove(d)}>Delete</button>
            </div>
          </li>
        ))}
      </ul>
    </div>
  );
}
