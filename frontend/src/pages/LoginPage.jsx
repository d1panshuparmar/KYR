import { useState } from 'react';
import { Navigate, useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext.jsx';

const FRIENDLY = {
  'auth/invalid-credential': 'Email or password is incorrect.',
  'auth/email-already-in-use': 'An account with this email already exists.',
  'auth/weak-password': 'Use at least 8 characters for your password.',
  'auth/too-many-requests': 'Too many attempts. Try again later.',
  'auth/popup-closed-by-user': 'Sign-in popup was closed.',
};

export default function LoginPage() {
  const { signedIn, firebaseEnabled, login, register, loginWithGoogle, resetPassword } = useAuth();
  const navigate = useNavigate();
  const [mode, setMode] = useState('login');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState(null);
  const [info, setInfo] = useState(null);
  const [busy, setBusy] = useState(false);

  if (!firebaseEnabled) {
    return (
      <div className="page narrow">
        <h2>Sign in</h2>
        <p className="notice">Firebase is not configured, so the app is running in local dev mode and you are signed in automatically. See README to enable Firebase Authentication.</p>
      </div>
    );
  }
  if (signedIn) return <Navigate to="/" replace />;

  async function run(fn) {
    setBusy(true); setError(null); setInfo(null);
    try { await fn(); navigate('/'); } catch (e) { setError(FRIENDLY[e.code] || 'Sign-in failed. Please try again.'); } finally { setBusy(false); }
  }

  async function submit(e) {
    e.preventDefault();
    if (mode === 'register' && password.length < 8) { setError(FRIENDLY['auth/weak-password']); return; }
    await run(() => (mode === 'login' ? login(email, password) : register(email, password)));
  }

  async function reset() {
    if (!email) { setError('Enter your email first.'); return; }
    try { await resetPassword(email); setInfo('If an account exists, a reset link has been sent.'); } catch { setInfo('If an account exists, a reset link has been sent.'); }
  }

  return (
    <div className="page narrow">
      <h2>{mode === 'login' ? 'Sign in' : 'Create account'}</h2>
      <p className="muted small">Signing in lets you keep encrypted history and a private document locker. You can also use the assistant as a guest.</p>
      <button className="btn wide" onClick={() => run(loginWithGoogle)} disabled={busy}>Continue with Google</button>
      <div className="or"><span>or</span></div>
      <form onSubmit={submit} className="stack">
        <input type="email" required autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="Email" aria-label="Email" />
        <input type="password" required autoComplete={mode === 'login' ? 'current-password' : 'new-password'} value={password}
          onChange={(e) => setPassword(e.target.value)} placeholder="Password" aria-label="Password" minLength={mode === 'register' ? 8 : undefined} />
        <button className="btn primary wide" disabled={busy}>{mode === 'login' ? 'Sign in' : 'Create account'}</button>
      </form>
      {error && <p className="error" role="alert">{error}</p>}
      {info && <p className="notice">{info}</p>}
      <div className="row space">
        <button className="linkish" onClick={() => setMode(mode === 'login' ? 'register' : 'login')}>
          {mode === 'login' ? 'New here? Create an account' : 'Have an account? Sign in'}
        </button>
        {mode === 'login' && <button className="linkish" onClick={reset}>Forgot password?</button>}
      </div>
    </div>
  );
}
