import { useState } from 'react';
import { useAuth } from '../context/AuthContext.jsx';
import { useApi } from '../lib/useApi.js';

export default function PrivacyPage() {
  const { signedIn, logout, firebaseEnabled } = useAuth();
  const api = useApi();
  const [msg, setMsg] = useState(null);
  const [error, setError] = useState(null);

  async function exportData() {
    try {
      const data = await api.exportData();
      const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url; a.download = 'kyr-my-data.json'; a.click();
      setTimeout(() => URL.revokeObjectURL(url), 10000);
    } catch (e) { setError(e.message); }
  }

  async function erase(deleteAccount) {
    const what = deleteAccount ? 'all your data AND your account' : 'all your conversations and documents';
    if (!confirm(`This permanently deletes ${what}. Continue?`)) return;
    try {
      await api.deleteAllData(deleteAccount);
      setMsg('Your data has been deleted.');
      if (deleteAccount) await logout();
    } catch (e) { setError(e.message); }
  }

  return (
    <div className="page prose">
      <h2>Privacy & security</h2>
      <ul>
        <li><strong>Guest mode stores nothing.</strong> Questions asked without signing in are not saved.</li>
        <li><strong>Identifiers are masked.</strong> Phone numbers, emails, Aadhaar, PAN, card and account numbers are replaced with placeholders before your question is sent to the AI model.</li>
        <li><strong>Encrypted storage.</strong> Signed-in conversations are encrypted with AES-256-GCM on our server before being saved in Firestore, in addition to Google Cloud's encryption at rest.</li>
        <li><strong>Private documents.</strong> Uploaded files live in private Cloud Storage; direct access is blocked by security rules and files are only streamed to you after your sign-in is verified.</li>
        <li><strong>Location is not stored.</strong> Coordinates are used only to look up nearby offices.</li>
        <li><strong>Verified sign-in.</strong> Every request is checked against Firebase Authentication, including token revocation.</li>
        <li><strong>Your rights.</strong> Download everything we hold about you, or erase it, at any time below (in line with the Digital Personal Data Protection Act, 2023).</li>
      </ul>

      {signedIn ? (
        <div className="row wrap">
          <button className="btn" onClick={exportData}>Download my data</button>
          <button className="btn danger" onClick={() => erase(false)}>Delete my conversations & documents</button>
          {firebaseEnabled && <button className="btn danger" onClick={() => erase(true)}>Delete my account</button>}
        </div>
      ) : (
        <p className="muted">Sign in to manage stored data.</p>
      )}
      {msg && <p className="notice">{msg}</p>}
      {error && <p className="error">{error}</p>}
    </div>
  );
}
