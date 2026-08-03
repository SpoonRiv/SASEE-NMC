# SASEE-NMC Maintenance Guide

## Project layout

- `src/`: Vue 3 frontend.
  - `layouts/`: application-level layouts.
  - `pages/`: route pages.
  - `components/`: reusable UI.
  - `services/`: HTTP API clients.
  - `stores/`: Pinia stores and store helpers.
  - `mocks/`: local fallback data for the demo.
  - `types/`: frontend domain and API types.
- `api/`: JDK 21 backend and SQLite schema/seeds.
- `scripts/`: repository maintenance and backend build scripts.

## Required verification

Run these commands after behavior-preserving changes:

```bash
npm run check
npm run lint
npm run build
npm run api:compile
```

For backend changes, also start `npm run api:start` and smoke-test at least login and `/api/dashboard/bootstrap`.

## Safety rules

- Never delete or commit `api/database/sqlite/media_center.db`.
- Never run `api:reset-test-db` unless the user explicitly asks to reset test data.
- Do not commit `outputs/`, runtime uploads, build outputs, logs, local environment files, credentials, or database backups.
- Keep API calls under the same-origin `/api` prefix so the Vite development proxy and a future reverse proxy use the same frontend code.
- Treat `src/mocks/` as fallback demo data, not as the production source of truth.
- Keep the Java package rooted at `org.sasee.nmc`; do not add tool- or IDE-specific package names.
- Preserve existing user changes in the dirty worktree and avoid broad reset or clean commands.

## Current scope

The backend is a zero-dependency local demo. Accounts and calendar entries use SQLite; several other business records are still in memory. Production authentication, full persistence, migrations, deployment, and backups require a separate production-hardening change.
