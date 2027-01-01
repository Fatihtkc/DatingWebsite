# SoulM frontend

React 18 + TypeScript (strict) + Vite, React Router, TanStack Query, react-hook-form + Zod, Axios.

## Run it

```bash
npm install
cp .env.example .env.local   # then edit VITE_API_BASE_URL if the API is not on :8080
npm run dev                   # http://localhost:3000
```

Open the app at **http://localhost:3000** (not 127.0.0.1): the backend's CORS allows exactly that origin.

| Command | Purpose |
|---|---|
| `npm run dev` | Dev server on port 3000 (fixed on purpose) |
| `npm run build` | Type-check, then production build |
| `npm run typecheck` | `tsc --noEmit` |
| `npm run lint` | ESLint |
| `npm test` | Vitest |

## Environment variables

| Name | Required | Notes |
|---|---|---|
| `VITE_API_BASE_URL` | production only (dev defaults to `http://localhost:8080`) | No trailing slash. Public values only: `VITE_*` is bundled into the browser. |

## What exists

* Transport: `src/api/` (two Axios instances, `ApiError` normalisation for the backend's error shapes including per-field validation messages, single-flight and cross-tab token refresh, token store).
* Auth: `src/features/auth/` (login, signup and refresh API, session restore on page load, logout, cross-tab logout, `RequireAuth` and `PublicOnly` guards, role redirects that refuse open-redirect targets).
* Public pages: landing, login, signup (account, e-mail code, profile, photos), forgot and reset password, not found.
* Member area (`/app`, role USER), with its own layout:
  * **Discover:** nearby people one at a time, distance slider, browser-side filters, Like / Pass / View profile, match notice.
  * **Profile** (`/app/users/:id`): gallery, details, Like, Message, Report.
  * **Likes**, **Matches** (unmatch with confirmation) and **Messages** (live chat over STOMP with history, reconnection, delivery state).
  * **My profile**, **profile editing**, **settings**, **blocked people** and **notifications**.
* Moderator area (`/moderator`, role MODERATOR): overview, users awaiting approval, pending photos, complaints, user search and detail, own profile, password change.

## What is not built yet

* The manager area: `/manager` still shows a **temporary** signed-in page.
* Sign-up leaves out Terms of Service and Privacy Policy consent on purpose. There is no text yet, and nothing on the backend stores consent.

The known backend gaps and bugs that affect this app (the likes list, photo loading, notification settings and others) are listed in the the architecture notes, section 14. `../docs/archive/backend-analysis-2026-10.md` is the older analysis and is partly outdated.

## Verification status (2026-11-22)

`npm run typecheck` passes, `npm test` passes (82 tests) and `npm run build` succeeds. `npm run lint` reports one error and one warning that predate the repository restructure. No end-to-end test has been run against a live backend.
