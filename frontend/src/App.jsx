import { NavLink, Route, Routes, Navigate } from 'react-router-dom';
import { useAuth } from './context/AuthContext.jsx';
import ChatPage from './pages/ChatPage.jsx';
import NearbyPage from './pages/NearbyPage.jsx';
import KnowledgePage from './pages/KnowledgePage.jsx';
import HistoryPage from './pages/HistoryPage.jsx';
import DocumentsPage from './pages/DocumentsPage.jsx';
import PrivacyPage from './pages/PrivacyPage.jsx';
import LoginPage from './pages/LoginPage.jsx';

function RequireAuth({ children }) {
  const { signedIn, loading } = useAuth();
  if (loading) return <div className="page"><p className="muted">Loading…</p></div>;
  return signedIn ? children : <Navigate to="/login" replace />;
}

export default function App() {
  const { user, signedIn, logout, firebaseEnabled } = useAuth();
  return (
    <div className="app">
      <header className="topbar">
        <NavLink to="/" className="brand">⚖️ KYR <span>Know Your Rights</span></NavLink>
        <nav>
          <NavLink to="/" end>Ask</NavLink>
          <NavLink to="/nearby">Nearby help</NavLink>
          <NavLink to="/laws">Laws</NavLink>
          {signedIn && <NavLink to="/history">History</NavLink>}
          {signedIn && <NavLink to="/documents">Documents</NavLink>}
          <NavLink to="/privacy">Privacy</NavLink>
        </nav>
        <div className="account">
          {signedIn ? (
            <>
              <span className="muted small" title={user.email}>{user.dev ? 'Dev mode' : (user.email || 'Signed in')}</span>
              {firebaseEnabled && <button className="btn ghost small" onClick={logout}>Sign out</button>}
            </>
          ) : (
            <NavLink to="/login" className="btn small">Sign in</NavLink>
          )}
        </div>
      </header>
      <main>
        <Routes>
          <Route path="/" element={<ChatPage />} />
          <Route path="/c/:conversationId" element={<RequireAuth><ChatPage /></RequireAuth>} />
          <Route path="/nearby" element={<NearbyPage />} />
          <Route path="/laws" element={<KnowledgePage />} />
          <Route path="/history" element={<RequireAuth><HistoryPage /></RequireAuth>} />
          <Route path="/documents" element={<RequireAuth><DocumentsPage /></RequireAuth>} />
          <Route path="/privacy" element={<PrivacyPage />} />
          <Route path="/login" element={<LoginPage />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </main>
      <footer className="footer">
        Legal information, not legal advice. Free legal aid: <a href="tel:15100">15100</a> · Emergency: <a href="tel:112">112</a>
      </footer>
    </div>
  );
}
