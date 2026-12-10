# KYR – Know Your Rights

A legal-help chatbot grounded in Indian law. You describe a problem in English or Hindi, by typing or speaking, and KYR:

1. **Understands** the problem and restates it.
2. **Identifies the legal area** (13 areas: criminal/FIR, domestic violence, family, consumer, employment, property/tenancy, cyber, RTI, senior citizens, child rights, cheque/banking, motor accidents, fundamental rights/legal aid).
3. **Retrieves the applicable laws and sections** from a curated knowledge base (BNS/BNSS/BSA 2023, Consumer Protection Act 2019, DV Act, POSH, RTI, NI Act s.138, IT Act, labour codes, and more).
4. **Explains them with annotations**: plain-language meaning, key case law, pitfalls, and how each one applies to your facts.
5. Gives a **step-by-step plan** with deadlines and the authorities to approach.
6. Lists the **documents and evidence** to gather and the facts it still needs.
7. Shows **nearby courts, police stations, legal-aid offices (DLSA), lawyers, consumer commissions and labour offices** on a map, plus national helplines.
8. Reads the answer aloud (**text-to-speech**) and takes **voice input** (speech-to-text).

```
React (Vite) ──HTTPS + Firebase ID token──▶ Spring Boot API ──▶ Claude (claude-opus-5-5, structured output)
  │ Web Speech API (STT/TTS)                    │  ├─ PII redaction
  │ Leaflet + OpenStreetMap                     │  ├─ Area classifier + BM25 retrieval over the knowledge base
  └ Firebase Auth (email / Google)              │  ├─ Citation check against the knowledge base
                                                │  ├─ Firestore (AES-GCM encrypted chats) + Cloud Storage (documents)
                                                │  └─ Overpass API (nearby places)
```

## How the RAG pipeline works

`backend/src/main/java/com/kyr/chat/ChatService.java`

1. **Redact**: phone numbers, emails, Aadhaar, PAN, card/account numbers and IFSC codes are masked before anything leaves the server.
2. **Classify and retrieve**: `KnowledgeBaseService` scores each legal area using keyword/phrase matches (including Hinglish terms such as *dahej*, *kiraya*, *chori*) plus BM25 retrieval evidence. It then re-ranks provisions to favour the top areas. Short follow-ups are retrieved together with the previous question.
3. **Generate**: Claude receives a static, cached system prompt plus the retrieved provisions (each with a `provisionId`), the standard procedure for the area, the requested language and the user's State. The response is a schema-checked `LegalAnswer` returned through the Anthropic Java SDK's structured outputs. Server-side refusal fallback is turned on.
4. **Check citations**: every cited provision is checked against the knowledge base. The UI marks each one as "From knowledge base" or "Not in knowledge base – verify".
5. **Offline mode**: with no `ANTHROPIC_API_KEY`, or if the model call fails, an answer is built from the knowledge base alone, so the app still works.

### Knowledge base

`backend/src/main/resources/kb/areas/*.json` has one file per legal area. Each file contains:
- `area`: id, name, description, classifier keywords and the kinds of places that help
- `provisions`: act, section, title, plain-language text, **annotation**, penalty/relief, keywords, official source
- `procedure`: steps, documents, authorities, time limits, helplines

`kb/institutions.json` lists national legal-service institutions (NALSA, Tele-Law, e-Daakhil, cybercrime portal, RBI Ombudsman, and others).

**To add law**, add a provision to the right area file (ids must be unique) and restart. To add a whole area, add a new file. No code changes are needed. The knowledge base is a summary for orientation. Have a lawyer review it before real-world use, and keep it current: the labour codes and the DPDP Rules are being brought into force in phases.

## Security and privacy

| Concern | Implementation |
|---|---|
| Authentication | Firebase Auth (email/password, Google). The backend checks every ID token with `verifyIdToken(token, checkRevoked=true)`. |
| Authorisation | All data is scoped by uid on the server. Firestore and Storage rules deny all direct client access (`firebase/*.rules`). |
| Encryption | Chat text and titles are encrypted with AES-256-GCM before they reach Firestore. The uid is bound as associated data. Google's encryption at rest applies as well. |
| PII minimisation | Identifiers are masked before the LLM call. Guest chats are never stored. Location is used only for the lookup. |
| Abuse | Per-user/IP rate limiting on chat, places and uploads; input length and pattern validation; uploads limited to PDF/PNG/JPEG checked by magic bytes, 10 MB, 100 files. |
| Transport and headers | Stateless API with no cookies (so no CSRF surface), strict CORS allow-list, CSP `default-src 'none'`, HSTS, nosniff, no-referrer, generic error bodies. |
| Data rights | `GET /api/me/export` downloads everything held; `DELETE /api/me/data?deleteAccount=true` erases it. |

## Running locally

Prerequisites: Java 25+, Maven 3.9+, Node 18+.

### 1. Backend

```bash
cd backend
# Optional: AI answers (without it, offline knowledge-base mode is used)
export ANTHROPIC_API_KEY=sk-ant-...
mvn spring-boot:run
```

With no Firebase credentials the backend runs in **local dev mode**: auth is bypassed with a dev user and data is kept in memory.

### 2. Frontend

```bash
cd frontend
cp .env.example .env     # optionally fill Firebase web config
npm install
npm run dev              # http://localhost:5173 (proxies /api to :8080)
```

Voice input needs Chrome, Edge or Safari, and the microphone only works on `localhost` or HTTPS.

### 3. Enabling Firebase

1. Create a Firebase project. Enable **Authentication** (Email/Password and Google), **Firestore** and **Storage**.
2. Deploy the rules: `cd firebase && firebase deploy --only firestore:rules,storage`.
3. Backend: download a service-account key (Project settings → Service accounts) and set:
   ```bash
   export FIREBASE_CREDENTIALS=/secure/path/service-account.json
   export FIREBASE_PROJECT_ID=your-project
   export FIREBASE_STORAGE_BUCKET=your-project.appspot.com
   export KYR_DATA_KEY=$(openssl rand -base64 32)   # keep this secret and back it up
   ```
4. Frontend `.env`: fill in `VITE_FIREBASE_*` from the web app config.
5. Production: set `KYR_CORS_ORIGINS=https://your-domain` and `VITE_API_URL=https://api.your-domain`, and serve both over HTTPS. `firebase.json` can host `frontend/dist` with security headers.

## Configuration (`backend/src/main/resources/application.yml`)

| Variable | Default | Purpose |
|---|---|---|
| `ANTHROPIC_API_KEY` | – | Enables Claude answers |
| `KYR_MODEL` | `claude-opus-5-5` | Model id |
| `FIREBASE_CREDENTIALS` / `FIREBASE_PROJECT_ID` / `FIREBASE_STORAGE_BUCKET` | – | Firebase Admin |
| `KYR_DATA_KEY` | – | Base64 32-byte AES key for chat encryption |
| `KYR_CORS_ORIGINS` | `http://localhost:5173` | Allowed browser origins |
| `kyr.security.rate-limit-per-minute` | 20 | Requests per user/IP per minute |
| `kyr.security.allow-guest-chat` | true | Allow chat without sign-in (nothing stored) |
| `kyr.places.overpass-url` | 3 public mirrors | OpenStreetMap Overpass endpoints, tried in order |

## API

| Method | Path | Auth | Description |
|---|---|---|---|
| POST | `/api/chat` | optional | Ask a question → structured legal answer |
| GET/DELETE | `/api/conversations[/{id}]` | user | History |
| GET | `/api/kb/areas`, `/api/kb/areas/{id}`, `/api/kb/search?q=`, `/api/kb/institutions` | public | Knowledge base |
| GET | `/api/places/nearby?lat&lng&radius&types` | public | Nearby courts, police, legal aid… |
| GET/POST/DELETE | `/api/documents`, `/api/documents/{id}/content` | user | Document locker |
| GET/DELETE | `/api/me`, `/api/me/export`, `/api/me/data` | user | Privacy controls |

## Tests

`cd backend && mvn test` runs 20 tests. They cover classification of 13 sample problems into the right legal area, section retrieval, the offline chat pipeline, guest non-persistence, PII redaction, encryption bound to each user, and nearby-places parsing and mirror fallback against a local stand-in Overpass server.

## Production notes

- The rate limiter and the in-memory places cache are per instance. Use Redis or an API gateway when you scale out.
- Public Overpass servers are free but often overloaded. Host your own Overpass instance, or switch `PlacesService` to the Google Places API, for reliability.
- KYR provides legal information, not legal advice. The disclaimer is shown on every answer.
