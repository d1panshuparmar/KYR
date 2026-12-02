import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { CircleMarker, MapContainer, Popup, TileLayer, useMap } from 'react-leaflet';
import { useApi } from '../lib/useApi.js';
import { PLACE_TYPES } from '../lib/constants.js';

const INDIA_CENTER = [22.5, 79];

function Recenter({ center, zoom }) {
  const map = useMap();
  useEffect(() => { if (center) map.setView(center, zoom); }, [center, zoom, map]);
  return null;
}

function km(m) { return m < 1000 ? `${m} m` : `${(m / 1000).toFixed(1)} km`; }

export default function NearbyPage() {
  const api = useApi();
  const [params] = useSearchParams();
  const initialTypes = (params.get('types') || 'court,police,legal_aid').split(',').filter((t) => PLACE_TYPES[t]);
  const [types, setTypes] = useState(initialTypes.length ? initialTypes : ['court', 'police', 'legal_aid']);
  const [radius, setRadius] = useState(5000);
  const [center, setCenter] = useState(null);
  const [places, setPlaces] = useState([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [query, setQuery] = useState('');
  const [institutions, setInstitutions] = useState([]);

  useEffect(() => { api.institutions().then(setInstitutions).catch(() => {}); }, [api]);

  useEffect(() => {
    if (!center) return;
    setBusy(true); setError(null);
    api.nearby(center[0], center[1], radius, types)
      .then(setPlaces)
      .catch((e) => setError(e.message))
      .finally(() => setBusy(false));
  }, [center, radius, types, api]);

  function locate() {
    if (!navigator.geolocation) { setError('Location is not available in this browser.'); return; }
    setError(null);
    navigator.geolocation.getCurrentPosition(
      (pos) => setCenter([pos.coords.latitude, pos.coords.longitude]),
      (err) => setError(err.code === 1 ? 'Location permission denied. Search for your city or area instead.' : 'Could not get your location.'),
      { enableHighAccuracy: false, timeout: 10000, maximumAge: 300000 },
    );
  }

  async function searchPlace(e) {
    e.preventDefault();
    if (!query.trim()) return;
    setError(null);
    try {
      // OpenStreetMap Nominatim geocoding (no key). Only the typed place name is sent.
      const res = await fetch(`https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=in&q=${encodeURIComponent(query)}`);
      const data = await res.json();
      if (!data.length) { setError('Place not found.'); return; }
      setCenter([parseFloat(data[0].lat), parseFloat(data[0].lon)]);
    } catch {
      setError('Search failed. Please try again.');
    }
  }

  const toggle = (t) => setTypes((cur) => (cur.includes(t) ? (cur.length > 1 ? cur.filter((x) => x !== t) : cur) : [...cur, t]));

  return (
    <div className="page nearby">
      <h2>Nearby courts & legal services</h2>
      <p className="muted">Your location is used only for this search and is never stored.</p>

      <div className="nearby-controls">
        <button className="btn primary" onClick={locate}>📍 Use my location</button>
        <form onSubmit={searchPlace} className="inline-form">
          <input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="or search a city / area / PIN" aria-label="Search place" />
          <button className="btn" type="submit">Search</button>
        </form>
        <select value={radius} onChange={(e) => setRadius(Number(e.target.value))} aria-label="Radius">
          {[2000, 5000, 10000, 25000].map((r) => <option key={r} value={r}>Within {r / 1000} km</option>)}
        </select>
      </div>

      <div className="type-filters">
        {Object.entries(PLACE_TYPES).map(([key, v]) => (
          <button key={key} className={`type-chip ${types.includes(key) ? 'on' : ''}`} style={{ '--c': v.color }} onClick={() => toggle(key)}>
            <span className="swatch" /> {v.label}
          </button>
        ))}
      </div>

      {error && <p className="error" role="alert">{error}</p>}

      <div className="nearby-grid">
        <div className="map-wrap">
          <MapContainer center={INDIA_CENTER} zoom={5} scrollWheelZoom className="map">
            <TileLayer
              attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'
              url="https://tile.openstreetmap.org/{z}/{x}/{y}.png"
              referrerPolicy="strict-origin-when-cross-origin"
            />
            <Recenter center={center} zoom={radius > 10000 ? 11 : 13} />
            {center && <CircleMarker center={center} radius={8} pathOptions={{ color: '#111', fillColor: '#fff', fillOpacity: 1 }}><Popup>You are here</Popup></CircleMarker>}
            {places.map((p) => (
              <CircleMarker key={p.id} center={[p.lat, p.lng]} radius={7}
                pathOptions={{ color: PLACE_TYPES[p.category]?.color || '#333', fillOpacity: 0.85 }}>
                <Popup>
                  <strong>{p.name}</strong><br />
                  {PLACE_TYPES[p.category]?.label} · {km(p.distanceMeters)}<br />
                  {p.address && <>{p.address}<br /></>}
                  <a href={`https://www.google.com/maps/dir/?api=1&destination=${p.lat},${p.lng}`} target="_blank" rel="noopener noreferrer">Directions ↗</a>
                </Popup>
              </CircleMarker>
            ))}
          </MapContainer>
        </div>

        <div className="place-list">
          {!center && <p className="muted">Share your location or search a place to see courts, police stations and legal-aid offices around you.</p>}
          {busy && <p className="muted">Searching…</p>}
          {center && !busy && places.length === 0 && !error && <p className="muted">Nothing found in this radius. Try a larger radius.</p>}
          {places.map((p) => (
            <div key={p.id} className="place">
              <div className="place-head">
                <span className="swatch" style={{ background: PLACE_TYPES[p.category]?.color }} />
                <strong>{p.name}</strong>
                <span className="muted small">{km(p.distanceMeters)}</span>
              </div>
              <div className="small muted">{PLACE_TYPES[p.category]?.label}{p.address ? ` · ${p.address}` : ''}</div>
              <div className="place-actions">
                <a className="small" href={`https://www.google.com/maps/dir/?api=1&destination=${p.lat},${p.lng}`} target="_blank" rel="noopener noreferrer">Directions</a>
                {p.phone && <a className="small" href={`tel:${p.phone}`}>Call</a>}
                {p.website && /^https?:\/\//.test(p.website) && <a className="small" href={p.website} target="_blank" rel="noopener noreferrer">Website</a>}
              </div>
            </div>
          ))}
        </div>
      </div>

      <h3>National legal-service institutions & helplines</h3>
      <div className="inst-grid">
        {institutions.map((i) => (
          <div key={i.name} className="inst">
            <strong>{i.name}</strong>
            <div className="small muted">{i.scope}</div>
            <p className="small">{i.note}</p>
            <div className="place-actions">
              {i.phone && <a className="small" href={`tel:${i.phone}`}>📞 {i.phone}</a>}
              {i.url && <a className="small" href={i.url} target="_blank" rel="noopener noreferrer">Website ↗</a>}
            </div>
          </div>
        ))}
      </div>
      <p className="small muted">Map data © OpenStreetMap contributors. Listings may be incomplete — confirm addresses and timings before visiting.</p>
    </div>
  );
}
