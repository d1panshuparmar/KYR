const BASE = import.meta.env.VITE_API_URL || '';

/** Small fetch wrapper that attaches the Firebase ID token and normalises errors. */
export function createApi(getToken) {
  async function request(path, { method = 'GET', body, form, raw } = {}) {
    const headers = {};
    const token = await getToken();
    if (token) headers.Authorization = `Bearer ${token}`;
    let payload;
    if (form) payload = form;
    else if (body !== undefined) {
      headers['Content-Type'] = 'application/json';
      payload = JSON.stringify(body);
    }
    const res = await fetch(BASE + path, { method, headers, body: payload });
    if (raw) {
      if (!res.ok) throw new Error(`Request failed (${res.status})`);
      return res;
    }
    if (res.status === 204) return null;
    let data = null;
    try { data = await res.json(); } catch { /* empty body */ }
    if (!res.ok) {
      const msg = data?.error || (res.status === 429 ? 'Too many requests, please wait a minute.' : `Request failed (${res.status})`);
      const err = new Error(msg);
      err.status = res.status;
      throw err;
    }
    return data;
  }

  return {
    status: () => request('/api/status'),
    chat: (payload) => request('/api/chat', { method: 'POST', body: payload }),
    conversations: () => request('/api/conversations'),
    conversation: (id) => request(`/api/conversations/${encodeURIComponent(id)}`),
    deleteConversation: (id) => request(`/api/conversations/${encodeURIComponent(id)}`, { method: 'DELETE' }),
    areas: () => request('/api/kb/areas'),
    area: (id) => request(`/api/kb/areas/${encodeURIComponent(id)}`),
    searchKb: (q) => request(`/api/kb/search?q=${encodeURIComponent(q)}`),
    institutions: () => request('/api/kb/institutions'),
    nearby: (lat, lng, radius, types) =>
      request(`/api/places/nearby?lat=${lat}&lng=${lng}&radius=${radius}&types=${encodeURIComponent(types.join(','))}`),
    documents: () => request('/api/documents'),
    uploadDocument: (file, note) => {
      const form = new FormData();
      form.append('file', file);
      if (note) form.append('note', note);
      return request('/api/documents', { method: 'POST', form });
    },
    downloadDocument: (id) => request(`/api/documents/${encodeURIComponent(id)}/content`, { raw: true }),
    deleteDocument: (id) => request(`/api/documents/${encodeURIComponent(id)}`, { method: 'DELETE' }),
    me: () => request('/api/me'),
    exportData: () => request('/api/me/export'),
    deleteAllData: (deleteAccount) => request(`/api/me/data?deleteAccount=${deleteAccount}`, { method: 'DELETE' }),
  };
}
