# NOVA AIoT — Phase 5 Completion Report (NOVA Studio Web Application)

> **Date:** 2026-12-11  
> **Phase Status:** **IMPLEMENTED · COMPILE_VERIFIED · HOST_TEST_VERIFIED**  
> **Stack:** React 18 + Vite 6 + TypeScript 5.7 + Tailwind CSS 3.4 + React Router 6 + TanStack Query 5 + React Hook Form + Zod + Lucide React + Vitest + React Testing Library (`jsdom`) — Pure Vite SPA (Option B architecture).

---

## 1. Delivered Scope (`apps/web/`)

All REST endpoints, request headers, RFC 9457 `ProblemDetail` fields, and `/ws/client` WebSocket envelopes were aligned directly against the implemented Java 21 + Spring Boot backend controllers and [public-api.v1.yaml](../../packages/api-contracts/public-api.v1.yaml).

### 1.1 Project & Build Configuration
- [package.json](../../apps/web/package.json): `dev`, `build`, `preview`, `typecheck`, `test`, and `test:watch` scripts verified under Node `v22.17.0` / npm `10.9.2`.
- [vite.config.ts](../../apps/web/vite.config.ts): Dev server on `:5173` with reverse proxy `/api` -> `http://localhost:8080` and `/ws` -> `ws://localhost:8080`, plus integrated Vitest `jsdom` configuration.
- [tsconfig.json](../../apps/web/tsconfig.json), [tailwind.config.ts](../../apps/web/tailwind.config.ts), [postcss.config.js](../../apps/web/postcss.config.js), [src/index.css](../../apps/web/src/index.css): Strict TypeScript (`strict: true`, `noUnusedLocals`, `noUnusedParameters`) and warm-slate + cyan/indigo light & dark CSS variables.

### 1.2 Core Libraries (`apps/web/src/lib/`)
- [types.ts](../../apps/web/src/lib/types.ts): Complete TypeScript contracts matching `AuthController`, `UserController`, `RobotController`, `IotDeviceController`, `ConversationController`, `GlobalExceptionHandler` (RFC 9457), and `ClientWebSocketHandler`.
- [api.ts](../../apps/web/src/lib/api.ts): Typed HTTP client with `Authorization: Bearer <token>`, single-flight 401 refresh via `POST /api/v1/auth/refresh`, RFC 9457 `ProblemDetail` (`ApiError`) parsing, and `X-Idempotency-Key` header support.
- [auth.tsx](../../apps/web/src/lib/auth.tsx): `AuthProvider`, `useAuth`, and `RequireAuth` route guard storing the access token strictly in memory and refresh token in `sessionStorage` for tab-scoped SPA reload.
- [ws.tsx](../../apps/web/src/lib/ws.tsx): `useRealtimeEvents` + `RealtimeProvider` connecting to `/ws/client?token=<jwt>` with exponential reconnect backoff (`1s` -> `16s`) and automatic TanStack Query cache invalidation on `ROBOT_*` and `DEVICE_*` events.
- [wavRecorder.ts](../../apps/web/src/lib/wavRecorder.ts): Push-to-Talk browser microphone capture and 16 kHz mono 16-bit signed PCM RIFF/WAVE encoder (`encodeWav16kMono` + `uint8ArrayToBase64`) for `POST /api/v1/conversations/{id}/voice-turn`.
- [theme.tsx](../../apps/web/src/lib/theme.tsx): Persisted Light/Dark theme provider.

### 1.3 Reusable UI & Pages (`apps/web/src/components/` & `apps/web/src/pages/`)
- Accessible shadcn-style UI primitives under `apps/web/src/components/ui/`: [Button.tsx](../../apps/web/src/components/ui/Button.tsx), [Card.tsx](../../apps/web/src/components/ui/Card.tsx), [Input.tsx](../../apps/web/src/components/ui/Input.tsx), [Badge.tsx](../../apps/web/src/components/ui/Badge.tsx), [Dialog.tsx](../../apps/web/src/components/ui/Dialog.tsx), [Skeleton.tsx](../../apps/web/src/components/ui/Skeleton.tsx), [Tabs.tsx](../../apps/web/src/components/ui/Tabs.tsx), [Toaster.tsx](../../apps/web/src/components/ui/Toaster.tsx), and [ProblemAlert.tsx](../../apps/web/src/components/ui/ProblemAlert.tsx).
- [NovaFace.tsx](../../apps/web/src/components/NovaFace.tsx): Clean geometric SVG 9-emotion robot face (`IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, `HAPPY`, `SAD`, `SURPRISED`, `SLEEPING`, `ERROR`) with `MIC`/`CAM` privacy indicators matching the Phase 4 firmware emotion engine.
- [AppLayout.tsx](../../apps/web/src/components/AppLayout.tsx): Responsive sidebar & topbar shell with live `/ws/client` connection badge, theme toggle, user summary, and sign-out action.
- [LandingPage.tsx](../../apps/web/src/pages/LandingPage.tsx) (`/`): Product showcase, live `/api/v1/health` status indicator, interactive 9-emotion face preview, Option B architecture & 5-step guardrail overview, and auth CTAs.
- [LoginPage.tsx](../../apps/web/src/pages/LoginPage.tsx) (`/login`) & [RegisterPage.tsx](../../apps/web/src/pages/RegisterPage.tsx) (`/register`): React Hook Form + Zod validation + RFC 9457 error presentation.
- [DashboardPage.tsx](../../apps/web/src/pages/DashboardPage.tsx) (`/app`): Real backend robot counts (online/offline), IoT device totals, recent conversations, live `/ws/client` event feed, and honest upcoming roadmap cards for Phases 7, 8, and 9.
- [RobotsPage.tsx](../../apps/web/src/pages/RobotsPage.tsx) (`/app/robots`): Fleet list, one-time pairing code modal (`POST /api/v1/robots/pairing-tokens`), speaker volume & display brightness sliders (`PATCH /api/v1/robots/{id}/settings`), event log (`GET /api/v1/robots/{id}/events`), and local expression preview.
- [ChatPage.tsx](../../apps/web/src/pages/ChatPage.tsx) (`/app/chat`): Conversation list & creation, multi-turn text chat (`X-Idempotency-Key`), Push-to-Talk 16 kHz WAV voice turns (`/voice-turn`), inline Piper TTS `<audio>` playback, explicit Java guardrail tool execution badges (`SUCCESS`/`ACKNOWLEDGED` vs `TIMEOUT (UNCONFIRMED)` / `PENDING_ACK` / `DENIED` / `FAILED`), and RFC 9457 error recovery.
- [IotPage.tsx](../../apps/web/src/pages/IotPage.tsx) (`/app/iot`): Device cards, Register Device modal (`POST /api/v1/devices`), idempotent ON/OFF/SYNC_STATE dispatch (`POST /api/v1/devices/{id}/commands`), honest `PENDING_ACK` status tracking with `Check ACK` polling (`GET /api/v1/devices/{id}/commands/{commandId}`), and live WebSocket ACK updates.
- [SettingsPage.tsx](../../apps/web/src/pages/SettingsPage.tsx) (`/app/settings`): Authoritative profile from `GET /api/v1/users/me`, Light/Dark theme toggle, and token/privacy controls.

---

## 2. Verification Results (Observed Output)

All verification commands were executed in `apps/web/` on 2026-12-11 and exited with code **`0`**:

| Check | Command | Observed Result |
| :--- | :--- | :--- |
| **TypeScript Typecheck** | `npm run typecheck` (`tsc --noEmit`) | **PASS** — `0` errors (exit `0`) |
| **Unit & UI Test Suite** | `npm test` (`vitest run`, Vitest `v2.1.9`, `jsdom`) | **PASS** — **`3` test files passed, `12` tests passed, `0` failed, `0` warnings** (`5.47s`) |
| **Production Bundle** | `npm run build` (`tsc --noEmit && vite build`, Vite `v6.4.6`) | **PASS** — `1666` modules transformed, built in `2.45s` |

### 2.1 Production Bundle Breakdown
- `dist/index.html`: `0.65 kB` (`gzip: 0.41 kB`)
- `dist/assets/index-C4u7Pl6F.css`: `24.43 kB` (`gzip: 5.45 kB`)
- `dist/assets/index-CZIcWKwf.js`: `432.32 kB` (`gzip: 127.24 kB`)

### 2.2 Automated Test Coverage (`apps/web/src/__tests__/`)
1. [auth.test.tsx](../../apps/web/src/__tests__/auth.test.tsx) (`5` tests): Protected `/app` redirect to `/login`, Zod registration validation, RFC 9457 401 Problem Details display, login -> dashboard -> logout refresh revocation, and workspace registration flow.
2. [robots-iot.test.tsx](../../apps/web/src/__tests__/robots-iot.test.tsx) (`3` tests): Robot pairing token modal + volume/brightness `PATCH` settings update, IoT `TURN_ON` with `X-Idempotency-Key` keeping `PENDING_ACK (Awaiting Device)` honest until `Check ACK` confirms `ACKNOWLEDGED`, and Register Device modal submission.
3. [chat-dashboard.test.tsx](../../apps/web/src/__tests__/chat-dashboard.test.tsx) (`4` tests): Real Dashboard counts & honest Phase 7/8/9 upcoming cards, multi-turn chat with distinct tool execution outcome badges (`TIMEOUT (UNCONFIRMED)` / `DENIED`) + RFC 9457 error banner, 44-byte RIFF/WAVE 16 kHz mono 16-bit PCM header verification, and `NovaFace` rendering all 9 robot expressions with privacy badges.

---

## 3. Honest Boundaries & Notes
- **No fabricated data or false ACK claims:** Dashboard counters reflect live API payloads; IoT commands remain `PENDING_ACK` until confirmed by `/ws/client` or `GET /api/v1/devices/{id}/commands/{commandId}`.
- **Phase 7/8/9 readiness:** Automation Rules (Phase 7), pgvector RAG / Pomodoro / Reminders (Phase 8), and Three.js 3D Digital Twin / OTA (Phase 9) are labeled explicitly as upcoming modules.
- **Live Browser Integration:** Backend CORS for Vite (`http://localhost:5173`, `http://localhost:4173`) was prepared in parallel in `SecurityConfig.java`; live browser-to-Docker E2E can be run whenever the local stack (`:8080` + `:8000`) is up via `npm run dev` in `apps/web/`.
