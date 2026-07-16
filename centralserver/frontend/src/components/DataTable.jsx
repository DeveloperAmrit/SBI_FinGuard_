import React, { useMemo, useState } from "react";
import { deriveColumns, formatValue, isRiskField, labelFor, parseDate } from "../utils.js";

const PAGE_SIZE = 25;

export default function DataTable({ rows, meta }) {
  const [query, setQuery] = useState("");
  const [sortKey, setSortKey] = useState(null);
  const [sortDir, setSortDir] = useState("desc");
  const [page, setPage] = useState(0);

  const columns = useMemo(() => deriveColumns(rows, meta), [rows, meta]);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return rows;
    return rows.filter((r) =>
      Object.values(r).some((v) => String(v ?? "").toLowerCase().includes(q))
    );
  }, [rows, query]);

  const sorted = useMemo(() => {
    if (!sortKey) return filtered;
    const copy = [...filtered];
    copy.sort((a, b) => {
      const av = a[sortKey];
      const bv = b[sortKey];
      const cmp = compare(sortKey, av, bv);
      return sortDir === "asc" ? cmp : -cmp;
    });
    return copy;
  }, [filtered, sortKey, sortDir]);

  const pageCount = Math.max(1, Math.ceil(sorted.length / PAGE_SIZE));
  const clampedPage = Math.min(page, pageCount - 1);
  const pageRows = sorted.slice(clampedPage * PAGE_SIZE, clampedPage * PAGE_SIZE + PAGE_SIZE);

  function toggleSort(key) {
    if (sortKey === key) {
      setSortDir((d) => (d === "asc" ? "desc" : "asc"));
    } else {
      setSortKey(key);
      setSortDir("desc");
    }
  }

  if (!rows.length) {
    return <div className="empty-panel">No {meta.singular}s recorded yet.</div>;
  }

  return (
    <div>
      <div className="table-toolbar">
        <input
          className="search"
          placeholder={`Search ${rows.length.toLocaleString()} ${meta.singular}s…`}
          value={query}
          onChange={(e) => {
            setQuery(e.target.value);
            setPage(0);
          }}
        />
        <span className="muted">
          {filtered.length.toLocaleString()} match{filtered.length === 1 ? "" : "es"}
        </span>
      </div>

      <div className="table-scroll">
        <table>
          <thead>
            <tr>
              {columns.map((c) => (
                <th key={c} onClick={() => toggleSort(c)}>
                  <span>{labelFor(c)}</span>
                  {sortKey === c && <span className="sort-caret">{sortDir === "asc" ? "▲" : "▼"}</span>}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {pageRows.map((row, i) => (
              <tr key={row.id ?? i}>
                {columns.map((c) => (
                  <td key={c}>
                    <Cell col={c} value={row[c]} accent={meta.accent} />
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {pageCount > 1 && (
        <div className="pager">
          <button disabled={clampedPage === 0} onClick={() => setPage(clampedPage - 1)}>
            ← Prev
          </button>
          <span className="muted">
            Page {clampedPage + 1} of {pageCount}
          </span>
          <button disabled={clampedPage >= pageCount - 1} onClick={() => setPage(clampedPage + 1)}>
            Next →
          </button>
        </div>
      )}
    </div>
  );
}

function Cell({ col, value, accent }) {
  const text = formatValue(col, value);

  if (isRiskField(col) && !isNaN(Number(value))) {
    const n = Number(value);
    const pct = n <= 1 ? n * 100 : n; // handle 0-1 or 0-100
    const tone = pct >= 70 ? "high" : pct >= 40 ? "med" : "low";
    return <span className={`risk risk-${tone}`}>{text}</span>;
  }

  if (typeof value === "boolean") {
    return <span className={`pill ${value ? "pill-yes" : "pill-no"}`}>{text}</span>;
  }

  if (/url|domain/i.test(col) && typeof value === "string" && value) {
    return <span className="mono" title={value}>{truncate(text, 60)}</span>;
  }

  if (/id|hash/i.test(col) && typeof value === "string" && value.length > 14) {
    return <span className="mono muted" title={value}>{truncate(value, 14)}</span>;
  }

  return <span title={text.length > 60 ? text : undefined}>{truncate(text, 90)}</span>;
}

function truncate(s, n) {
  s = String(s);
  return s.length > n ? s.slice(0, n - 1) + "…" : s;
}

function compare(key, a, b) {
  const da = parseDate(a);
  const db = parseDate(b);
  if (da && db) return da - db;
  const na = Number(a);
  const nb = Number(b);
  if (!isNaN(na) && !isNaN(nb)) return na - nb;
  return String(a ?? "").localeCompare(String(b ?? ""));
}
