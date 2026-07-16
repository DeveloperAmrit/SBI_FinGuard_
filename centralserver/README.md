# FinGuard Central Server

The Central Server Manager (CSM) is the cloud brain behind the FinGuard mobile
app. It exposes a REST API backed by Supabase for the app to verify senders,
report threats, and file fraud complaints — plus a read-only **operations
dashboard** for monitoring everything the network has collected.

```
centralserver/
├── backend/      Go API (Supabase-backed) + admin dashboard API
└── frontend/     React + Vite operations dashboard (served by the backend)
```

## Backend (`backend/`)

Go HTTP server. Mobile-facing CRUD endpoints are protected by JWT + trusted
device (`middleware/auth.go`). A separate **read-only admin API** powers the
dashboard, guarded by a shared `ADMIN_API_KEY` (`middleware/admin.go`).

| Method | Route | Auth | Purpose |
|--------|-------|------|---------|
| GET | `/api/health` | none | liveness |
| \* | `/api/users`, `/api/user-devices`, `/api/suspicious-*`, `/api/frauds-described`, `/api/nae-*` | JWT + device | app CRUD |
| GET | `/api/admin/dashboard` | `X-Admin-Key` | every table + counts in one payload |
| GET | `/api/admin/table?name=<table>` | `X-Admin-Key` | a single table |
| GET | `/` | none | serves the built dashboard (`../frontend/dist`) |

### Run

```bash
cd backend
cp .env.example .env   # fill in Supabase creds + choose an ADMIN_API_KEY
go run .                # listens on :8080
```

Required env: `SUPABASE_URL`, `SUPABASE_SERVICE_ROLE_KEY`, `SUPABASE_JWT_SECRET`,
`ADMIN_API_KEY`. Optional: `PORT`, `FRONTEND_DIST`.

## Frontend (`frontend/`)

React + Vite single-page dashboard. Dark, dashboard-style UI with headline stat
cards, activity/threat charts, and searchable/sortable tables for every dataset.
Columns render dynamically from the API, so new fields show up automatically.

### Develop

```bash
cd frontend
npm install
npm run dev        # http://localhost:5173, proxies /api -> :8080
```

Enter the `ADMIN_API_KEY` on the unlock screen (stored in the browser only).

### Build for production

```bash
cd frontend
npm run build      # outputs frontend/dist
```

Then run the backend — it auto-serves `frontend/dist` at `/`, so the whole thing
is available on `http://localhost:8080`.
