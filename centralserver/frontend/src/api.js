// Thin client for the central server's read-only admin API.
// The admin key is kept in localStorage and sent as X-Admin-Key.

const API_BASE = import.meta.env.VITE_API_BASE || "";
const KEY_STORAGE = "finguard.adminKey";

export function getAdminKey() {
  return localStorage.getItem(KEY_STORAGE) || "";
}

export function setAdminKey(key) {
  if (key) localStorage.setItem(KEY_STORAGE, key);
  else localStorage.removeItem(KEY_STORAGE);
}

export class ApiError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

async function request(path) {
  const key = getAdminKey();
  const res = await fetch(`${API_BASE}${path}`, {
    headers: key ? { "X-Admin-Key": key } : {},
  });
  if (!res.ok) {
    const text = await res.text().catch(() => "");
    throw new ApiError(res.status, text || `Request failed (${res.status})`);
  }
  return res.json();
}

// Returns { generatedAt, counts, tables, errors? }
export function fetchDashboard() {
  return request("/api/admin/dashboard");
}
