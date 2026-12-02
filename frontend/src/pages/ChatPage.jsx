import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import AnswerCard from '../components/AnswerCard.jsx';
import { useAuth } from '../context/AuthContext.jsx';
import { useApi } from '../lib/useApi.js';
import { useSpeechRecognition, useSpeechSynthesis } from '../lib/speech.js';
import { EXAMPLES, STATES, T } from '../lib/constants.js';

let nextId = 1;
const uid = () => `m${nextId++}`;

function loadPref(key, fallback) {
  try { return localStorage.getItem(key) || fallback; } catch { return fallback; }
}
function savePref(key, value) {
  try { localStorage.setItem(key, value); } catch { /* storage unavailable */ }
}

export default function ChatPage() {
  const { conversationId: routeId } = useParams();
  const navigate = useNavigate();
  const { signedIn } = useAuth();
  const api = useApi();

  const [messages, setMessages] = useState([]);
  const [conversationId, setConversationId] = useState(routeId || null);
  const [input, setInput] = useState('');
  const [language, setLanguage] = useState(() => loadPref('kyr.lang', 'en'));
  const [state, setState] = useState(() => loadPref('kyr.state', ''));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [status, setStatus] = useState(null);
  const bottomRef = useRef(null);
  const t = T[language];

  const speech = useSpeechSynthesis();
  const mic = useSpeechRecognition(language, (text) => setInput((prev) => (prev ? prev + ' ' : '') + text));

  useEffect(() => { api.status().then(setStatus).catch(() => setStatus(null)); }, [api]);
  useEffect(() => { savePref('kyr.lang', language); }, [language]);
  useEffect(() => { savePref('kyr.state', state); }, [state]);

  // Load a saved conversation
  useEffect(() => {
    if (!routeId) { setMessages([]); setConversationId(null); return; }
    setConversationId(routeId);
    api.conversation(routeId)
      .then((msgs) => setMessages(msgs.map((m) => ({
        id: uid(), role: m.role, text: m.text, response: m.answer ? { answer: m.answer } : null,
      }))))
      .catch((e) => setError(e.message));
  }, [routeId, api]);

  useEffect(() => { bottomRef.current?.scrollIntoView({ behavior: 'smooth' }); }, [messages, busy]);

  async function send(textArg) {
    const text = (textArg ?? input).trim();
    if (!text || busy) return;
    if (mic.listening) mic.stop();
    speech.cancel();
    setError(null);
    setInput('');
    const userMsg = { id: uid(), role: 'user', text };
    setMessages((m) => [...m, userMsg]);
    setBusy(true);
    try {
      const guestHistory = signedIn ? null : messages.slice(-12).map((m) => ({
        role: m.role, text: m.role === 'assistant' ? (m.response?.answer?.spokenSummary || '') : m.text,
      }));
      const res = await api.chat({
        message: text, conversationId: signedIn ? conversationId : null, language, state: state || null, guestHistory,
      });
      const botId = uid();
      setMessages((m) => [...m, { id: botId, role: 'assistant', text: res.answer.spokenSummary, response: res }]);
      // Keep the URL as-is (changing route would remount this page); the conversation is listed in History.
      if (res.conversationId) setConversationId(res.conversationId);
    } catch (e) {
      setError(e.message);
      setMessages((m) => m.filter((x) => x.id !== userMsg.id));
      setInput(text);
    } finally {
      setBusy(false);
    }
  }

  function newChat() {
    speech.cancel();
    setMessages([]);
    setConversationId(null);
    setError(null);
    if (routeId) navigate('/');
  }

  return (
    <div className="page chat">
      <div className="chat-toolbar">
        <div className="seg" role="group" aria-label="Language">
          <button className={language === 'en' ? 'on' : ''} onClick={() => setLanguage('en')}>English</button>
          <button className={language === 'hi' ? 'on' : ''} onClick={() => setLanguage('hi')}>हिन्दी</button>
        </div>
        <select value={state} onChange={(e) => setState(e.target.value)} aria-label="Your State or UT">
          <option value="">State / UT (optional)</option>
          {STATES.map((s) => <option key={s} value={s}>{s}</option>)}
        </select>
        {messages.length > 0 && <button className="btn ghost small" onClick={newChat}>+ New question</button>}
        {status && !status.ai && <span className="badge warn" title="No LLM configured on the backend (start Ollama, or set KYR_LLM_* / ANTHROPIC_API_KEY)">Offline KB mode</span>}
      </div>

      {messages.length === 0 && (
        <div className="hero">
          <h1>{language === 'hi' ? 'अपने अधिकार जानें' : 'Know your rights.'}</h1>
          <p className="muted">
            {language === 'hi'
              ? 'अपनी समस्या बताइए — हम कानूनी क्षेत्र पहचानेंगे, लागू धाराएँ समझाएँगे, कदम बताएँगे और नज़दीकी अदालत व विधिक सहायता दिखाएँगे।'
              : 'Describe your problem. KYR identifies the legal area, finds the sections that apply, explains them, gives you a step-by-step plan and shows nearby courts and legal-aid offices.'}
          </p>
          <div className="examples">
            {EXAMPLES[language].map((ex) => <button key={ex} className="chip-btn" onClick={() => send(ex)}>{ex}</button>)}
          </div>
          {!signedIn && (
            <p className="small muted">
              You are using guest mode — nothing is saved. <Link to="/login">Sign in</Link> to keep your history and documents.
            </p>
          )}
        </div>
      )}

      <div className="thread">
        {messages.map((m) => (
          m.role === 'user'
            ? <div key={m.id} className="bubble user">{m.text}</div>
            : (
              <div key={m.id} className="bubble bot">
                {m.response
                  ? <AnswerCard id={m.id} response={m.response} language={language} onAsk={send} speech={speech} />
                  : <p>{m.text}</p>}
              </div>
            )
        ))}
        {busy && (
          <div className="bubble bot typing">
            <span className="dot" /><span className="dot" /><span className="dot" />
            <span className="muted small">Analysing your problem and searching the law…</span>
          </div>
        )}
        <div ref={bottomRef} />
      </div>

      {error && <p className="error" role="alert">{error}</p>}
      {mic.error && <p className="error" role="alert">{mic.error}</p>}

      <form className="composer" onSubmit={(e) => { e.preventDefault(); send(); }}>
        <textarea
          value={mic.listening && mic.interim ? `${input} ${mic.interim}` : input}
          onChange={(e) => setInput(e.target.value)}
          onKeyDown={(e) => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); send(); } }}
          placeholder={mic.listening ? t.listening : t.placeholder}
          maxLength={4000}
          rows={2}
          aria-label="Your question"
        />
        {mic.supported && (
          <button
            type="button"
            className={`btn mic ${mic.listening ? 'live' : ''}`}
            onClick={mic.listening ? mic.stop : mic.start}
            aria-label={mic.listening ? 'Stop voice input' : 'Start voice input'}
            title={language === 'hi' ? 'हिन्दी में बोलें' : 'Speak (English)'}
          >
            {mic.listening ? '■' : '🎤'}
          </button>
        )}
        <button className="btn primary" type="submit" disabled={busy || !input.trim()}>{t.send}</button>
      </form>
      <p className="small muted center">Phone numbers, Aadhaar, PAN and emails are masked before your question is analysed.</p>
    </div>
  );
}
