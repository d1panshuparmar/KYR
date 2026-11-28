import { useCallback, useEffect, useRef, useState } from 'react';

const LANG = { en: 'en-IN', hi: 'hi-IN' };

/** Speech-to-text using the browser's Web Speech API (Chrome, Edge, Safari). */
export function useSpeechRecognition(language, onFinal) {
  const Recognition = typeof window !== 'undefined' && (window.SpeechRecognition || window.webkitSpeechRecognition);
  const [listening, setListening] = useState(false);
  const [interim, setInterim] = useState('');
  const [error, setError] = useState(null);
  const recRef = useRef(null);
  const onFinalRef = useRef(onFinal);
  onFinalRef.current = onFinal;

  const stop = useCallback(() => { recRef.current?.stop(); }, []);

  const start = useCallback(() => {
    if (!Recognition) { setError('Voice input is not supported in this browser. Try Chrome or Edge.'); return; }
    setError(null);
    const rec = new Recognition();
    rec.lang = LANG[language] || 'en-IN';
    rec.interimResults = true;
    rec.continuous = false;
    rec.onresult = (e) => {
      let finalText = '';
      let interimText = '';
      for (let i = e.resultIndex; i < e.results.length; i++) {
        const t = e.results[i][0].transcript;
        if (e.results[i].isFinal) finalText += t; else interimText += t;
      }
      setInterim(interimText);
      if (finalText) onFinalRef.current(finalText.trim());
    };
    rec.onerror = (e) => setError(e.error === 'not-allowed' ? 'Microphone permission was denied.' : `Voice error: ${e.error}`);
    rec.onend = () => { setListening(false); setInterim(''); };
    recRef.current = rec;
    rec.start();
    setListening(true);
  }, [Recognition, language]);

  useEffect(() => () => recRef.current?.abort(), []);

  return { supported: Boolean(Recognition), listening, interim, error, start, stop };
}

/** Text-to-speech using speechSynthesis; picks a voice matching the language when available. */
export function useSpeechSynthesis() {
  const supported = typeof window !== 'undefined' && 'speechSynthesis' in window;
  const [speakingId, setSpeakingId] = useState(null);

  const speak = useCallback((id, text, language) => {
    if (!supported || !text) return;
    window.speechSynthesis.cancel();
    const u = new SpeechSynthesisUtterance(text);
    u.lang = LANG[language] || 'en-IN';
    const voice = window.speechSynthesis.getVoices().find((v) => v.lang === u.lang)
      || window.speechSynthesis.getVoices().find((v) => v.lang.startsWith(u.lang.slice(0, 2)));
    if (voice) u.voice = voice;
    u.rate = 0.95;
    u.onend = () => setSpeakingId(null);
    u.onerror = () => setSpeakingId(null);
    setSpeakingId(id);
    window.speechSynthesis.speak(u);
  }, [supported]);

  const cancel = useCallback(() => {
    if (supported) window.speechSynthesis.cancel();
    setSpeakingId(null);
  }, [supported]);

  useEffect(() => () => { if (supported) window.speechSynthesis.cancel(); }, [supported]);

  return { supported, speakingId, speak, cancel };
}
