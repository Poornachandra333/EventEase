# EventEase frontend

This directory contains the EventEase React single-page application. It provides account registration/login, event discovery and details, booking/payment screens, booking history, an AI assistant, and administrator screens for venues, events, and ticket types. The source is under `src/`; `App.tsx` defines the client routes.

## Stack

React 19, TypeScript 6, React Router 7, Vite 8, Tailwind CSS 4, Axios, date-fns, and Lucide React. Use Node.js 20.19+ or 22.12+ and npm (Vite 8 engine range).

## Run and build

```powershell
npm ci
npm run dev
```

Vite serves the app at `http://localhost:5173`. The development defaults are the main API at `http://localhost:8080` and Event Service at `http://localhost:8082`. To point at the Compose main API instead, set `VITE_API_BASE_URL=http://localhost:8081` in the process environment before starting Vite. `VITE_EVENT_API_BASE_URL` overrides the Event Service URL.

```powershell
npm run build
npm run lint
```

The build runs TypeScript project compilation and the Vite production build. The lint script runs Oxlint. There is no browser E2E suite in this repository; a successful build does not verify browser flows.

The frontend stores the bearer JWT in browser local storage and attaches it to API requests. Production HttpOnly-cookie authentication is not implemented.

See the [root README](../README.md) and [project story](../docs/PROJECT_STORY.md) for backend setup, architecture, workflows, security details, and limitations.
