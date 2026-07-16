import { prettify } from "./tableConfig.js";

// ---- Field detection -------------------------------------------------------

const TIME_KEYS = /(created_at|updated_at|timestamp|_at|date|time|last_seen)/i;
const RISK_KEYS = /(risk|score|confidence|severity)/i;
const AMOUNT_KEYS = /(amount|inr|value|sum)/i;

export function isTimeField(key) {
  return TIME_KEYS.test(key);
}
export function isRiskField(key) {
  return RISK_KEYS.test(key);
}
export function isAmountField(key) {
  return AMOUNT_KEYS.test(key);
}

// Build the ordered union of columns across a set of rows, using the table's
// primary/secondary hints first, then whatever else appears.
export function deriveColumns(rows, meta) {
  const seen = new Set();
  const cols = [];
  const push = (k) => {
    if (k && !seen.has(k)) {
      seen.add(k);
      cols.push(k);
    }
  };

  const keysPresent = new Set();
  rows.forEach((r) => Object.keys(r || {}).forEach((k) => keysPresent.add(k)));

  (meta.primary || []).forEach((k) => keysPresent.has(k) && push(k));
  (meta.secondary || []).forEach((k) => keysPresent.has(k) && push(k));
  // id usually last-ish but keep it visible
  Array.from(keysPresent).forEach((k) => push(k));
  return cols;
}

// Pick the best "headline" value for a row (used in top-lists).
export function primaryValue(row, meta) {
  for (const k of meta.primary || []) {
    if (row[k] != null && row[k] !== "") return row[k];
  }
  // fall back to first non-id string field
  for (const [k, v] of Object.entries(row)) {
    if (k !== "id" && typeof v === "string" && v) return v;
  }
  return row.id ?? "—";
}

// ---- Formatting ------------------------------------------------------------

export function formatValue(key, value) {
  if (value == null || value === "") return "—";

  if (isTimeField(key)) {
    const d = parseDate(value);
    if (d) return d.toLocaleString();
  }

  if (typeof value === "boolean") return value ? "Yes" : "No";

  if (typeof value === "object") {
    try {
      return JSON.stringify(value);
    } catch {
      return String(value);
    }
  }

  if (isAmountField(key) && !isNaN(Number(value))) {
    return "₹" + Number(value).toLocaleString("en-IN");
  }

  return String(value);
}

export function parseDate(value) {
  if (value == null) return null;
  // epoch millis or seconds
  if (typeof value === "number") {
    const ms = value > 1e12 ? value : value * 1000;
    const d = new Date(ms);
    return isNaN(d) ? null : d;
  }
  const d = new Date(value);
  return isNaN(d) ? null : d;
}

export function firstTimeField(row) {
  for (const k of Object.keys(row)) {
    if (isTimeField(k) && parseDate(row[k])) return k;
  }
  return null;
}

export function labelFor(key) {
  return prettify(key);
}

// ---- Aggregation -----------------------------------------------------------

// Count rows per calendar day over the last `days` days across the given rows.
export function timeSeries(rows, days = 30) {
  const buckets = new Map();
  const now = new Date();
  for (let i = days - 1; i >= 0; i--) {
    const d = new Date(now);
    d.setHours(0, 0, 0, 0);
    d.setDate(d.getDate() - i);
    buckets.set(dayKey(d), 0);
  }
  rows.forEach((r) => {
    const tk = firstTimeField(r);
    if (!tk) return;
    const d = parseDate(r[tk]);
    if (!d) return;
    const key = dayKey(d);
    if (buckets.has(key)) buckets.set(key, buckets.get(key) + 1);
  });
  return Array.from(buckets.entries()).map(([k, v]) => ({ label: k, value: v }));
}

function dayKey(d) {
  return `${d.getMonth() + 1}/${d.getDate()}`;
}

// Frequency breakdown of a categorical field, top N.
export function breakdown(rows, candidateKeys, topN = 6) {
  const key = candidateKeys.find((k) => rows.some((r) => r[k] != null && r[k] !== ""));
  if (!key) return { key: null, items: [] };
  const counts = new Map();
  rows.forEach((r) => {
    const v = r[key];
    if (v == null || v === "") return;
    const label = String(v);
    counts.set(label, (counts.get(label) || 0) + 1);
  });
  const items = Array.from(counts.entries())
    .map(([label, value]) => ({ label, value }))
    .sort((a, b) => b.value - a.value)
    .slice(0, topN);
  return { key, items };
}

// Top rows ranked by a numeric field (e.g. report_count), labelled by the first
// available label key. Returns [{ label, value }].
export function topByNumeric(rows, labelKeys, valueKey, topN = 6) {
  const labelKey = labelKeys.find((k) => rows.some((r) => r[k] != null && r[k] !== ""));
  if (!labelKey) return [];
  return rows
    .map((r) => ({ label: String(r[labelKey]), value: Number(r[valueKey]) || 0 }))
    .filter((d) => d.value > 0)
    .sort((a, b) => b.value - a.value)
    .slice(0, topN);
}

export function sumField(rows, candidateKeys) {
  const key = candidateKeys.find((k) => rows.some((r) => !isNaN(Number(r[k]))));
  if (!key) return 0;
  return rows.reduce((acc, r) => {
    const n = Number(r[key]);
    return acc + (isNaN(n) ? 0 : n);
  }, 0);
}
