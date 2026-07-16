import React, { useEffect, useMemo, useState } from "react";
import { ApiError, fetchDashboard, getAdminKey, setAdminKey } from "./api.js";
import { TABLE_ORDER, THREAT_TABLES, metaFor } from "./tableConfig.js";
import { breakdown, primaryValue, sumField, timeSeries, topByNumeric } from "./utils.js";
import DataTable from "./components/DataTable.jsx";
import { BarChart, Donut, Sparkline } from "./components/Charts.jsx";

export default function App() {
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [needKey, setNeedKey] = useState(!getAdminKey());
  const [tab, setTab] = useState("overview");
  const [lastUpdated, setLastUpdated] = useState(null);

  async function load() {
    setLoading(true);
    setError(null);
    try {
      const d = await fetchDashboard();
      setData(d);
      setLastUpdated(new Date());
      setNeedKey(false);
    } catch (e) {
      if (e instanceof ApiError && (e.status === 401 || e.status === 503)) {
        setNeedKey(true);
      }
      setError(e.message || String(e));
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    if (getAdminKey()) load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  if (needKey) {
    return <KeyGate onSaved={load} error={error} loading={loading} />;
  }

  const tables = data?.tables || {};
  const present = TABLE_ORDER.filter((t) => tables[t] !== undefined);

  return (
    <div className="app">
      <Header lastUpdated={lastUpdated} loading={loading} onRefresh={load} onLock={() => { setAdminKey(""); setNeedKey(true); setData(null); }} />

      <nav className="tabs">
        <button className={tab === "overview" ? "tab active" : "tab"} onClick={() => setTab("overview")}>
          📊 Overview
        </button>
        {present.map((t) => {
          const m = metaFor(t);
          return (
            <button key={t} className={tab === t ? "tab active" : "tab"} onClick={() => setTab(t)}>
              <span>{m.icon}</span> {m.label}
              <span className="tab-count">{(tables[t] || []).length}</span>
            </button>
          );
        })}
      </nav>

      {error && !data && <div className="banner error">{error}</div>}
      {data?.errors && (
        <div className="banner warn">
          Some tables reported errors: {Object.keys(data.errors).join(", ")}
        </div>
      )}

      {tab === "overview" ? (
        <Overview tables={tables} />
      ) : (
        <section className="panel">
          <div className="panel-head">
            <h2>
              {metaFor(tab).icon} {metaFor(tab).label}
            </h2>
          </div>
          <DataTable rows={tables[tab] || []} meta={metaFor(tab)} />
        </section>
      )}

      <footer className="foot">
        FinGuard Central · read-only operations dashboard
        {data?.generatedAt && <> · data generated {new Date(data.generatedAt).toLocaleString()}</>}
      </footer>
    </div>
  );
}

// ---------------------------------------------------------------------------

function Header({ lastUpdated, loading, onRefresh, onLock }) {
  return (
    <header className="topbar">
      <div className="brand">
        <span className="shield">🛡️</span>
        <div>
          <h1>FinGuard Central</h1>
          <p>Fraud intelligence · operations dashboard</p>
        </div>
      </div>
      <div className="topbar-actions">
        {lastUpdated && <span className="muted">Updated {lastUpdated.toLocaleTimeString()}</span>}
        <button className="btn" onClick={onRefresh} disabled={loading}>
          {loading ? "Refreshing…" : "↻ Refresh"}
        </button>
        <button className="btn ghost" onClick={onLock} title="Forget admin key">
          Lock
        </button>
      </div>
    </header>
  );
}

function Overview({ tables }) {
  const get = (t) => tables[t] || [];

  const totalThreats = THREAT_TABLES.reduce((a, t) => a + get(t).length, 0);
  const frauds = get("frauds_described");
  const fraudAmount = sumField(frauds, ["amount"]);
  const devices = get("user_devices");
  const openFrauds = frauds.filter((f) => ["pending", "under_review"].includes(f.case_status)).length;

  // Key metric cards
  const cards = [
    { key: "threats", label: "Total Threat Entries", value: totalThreats, icon: "🛡️", accent: "#f87171", sub: "numbers · URLs · emails · profiles · APKs" },
    { key: "frauds_described", label: "Frauds Filed", value: frauds.length, icon: "🚨", accent: "#ef4444", sub: `${openFrauds} open · ₹${fraudAmount.toLocaleString("en-IN")} reported` },
    { key: "suspicious_numbers", label: "Suspicious Numbers", value: get("suspicious_numbers").length, icon: "☎️", accent: "#fb923c" },
    { key: "suspicious_urls", label: "Suspicious URLs", value: get("suspicious_urls").length, icon: "🔗", accent: "#f59e0b" },
    { key: "suspicious_emails", label: "Suspicious Emails", value: get("suspicious_emails").length, icon: "✉️", accent: "#fbbf24" },
    { key: "suspicious_profiles", label: "Suspicious Profiles", value: get("suspicious_profiles").length, icon: "👤", accent: "#a78bfa" },
    { key: "suspicious_apks", label: "Suspicious APKs", value: get("suspicious_apks").length, icon: "📦", accent: "#22d3ee" },
    { key: "users", label: "Registered Users", value: get("users").length, icon: "👥", accent: "#38bdf8" },
    { key: "user_devices", label: "Devices", value: devices.length, icon: "📱", accent: "#34d399", sub: `${devices.filter((d) => d.is_trusted).length} trusted · ${devices.filter((d) => d.is_active).length} active` },
    { key: "awareness", label: "Awareness Content", value: get("nae_stories").length + get("nae_questions").length, icon: "📖", accent: "#4ade80", sub: `${get("nae_stories").length} stories · ${get("nae_questions").length} quiz` },
  ];

  // Threat entries per type
  const threatBars = THREAT_TABLES
    .map((t) => ({ label: metaFor(t).label.replace("Suspicious ", ""), value: get(t).length }))
    .filter((d) => d.value > 0);

  // Activity over time (uses first_reported_at / time_of_report / created_at)
  const allThreatRows = THREAT_TABLES.flatMap((t) => get(t)).concat(frauds);
  const series = timeSeries(allThreatRows, 30);
  const hasSeries = series.some((s) => s.value > 0);

  // Threats by risk level (across all threat tables)
  const riskLevels = breakdown(THREAT_TABLES.flatMap((t) => get(t)), ["risk_level"], 6);

  // Frauds by case status
  const fraudStatus = breakdown(frauds, ["case_status", "severity"]);

  // Most-reported numbers (by report_count)
  const topNumbers = topByNumeric(get("suspicious_numbers"), ["mobile_number"], "report_count", 6);

  return (
    <>
      <section className="cards">
        {cards.map((c) => (
          <div className="card" key={c.key} style={{ "--accent": c.accent }}>
            <div className="card-icon">{c.icon}</div>
            <div className="card-body">
              <div className="card-value">{c.value.toLocaleString()}</div>
              <div className="card-label">{c.label}</div>
              {c.sub && <div className="card-sub">{c.sub}</div>}
            </div>
          </div>
        ))}
      </section>

      <section className="grid">
        <Widget title="Reported activity — last 30 days" span={2}>
          {hasSeries ? (
            <Sparkline data={series} accent="#38bdf8" />
          ) : (
            <div className="chart-empty">No timestamped records to plot</div>
          )}
        </Widget>

        <Widget title="Threat entries by type">
          <BarChart data={threatBars} accent="#f87171" />
        </Widget>

        <Widget title="Threats by risk level">
          {riskLevels.items.length ? (
            <Donut data={riskLevels.items} />
          ) : (
            <div className="chart-empty">No risk-level data</div>
          )}
        </Widget>

        <Widget title={fraudStatus.key ? `Frauds by ${labelize(fraudStatus.key)}` : "Frauds breakdown"}>
          {fraudStatus.items.length ? (
            <Donut data={fraudStatus.items} />
          ) : (
            <div className="chart-empty">No fraud complaints yet</div>
          )}
        </Widget>

        <Widget title="Most-reported numbers">
          {topNumbers.length ? (
            <BarChart data={topNumbers} accent="#fb923c" />
          ) : (
            <div className="chart-empty">No suspicious numbers yet</div>
          )}
        </Widget>

        <Widget title="Latest fraud complaints" span={2}>
          <RecentList rows={frauds} meta={metaFor("frauds_described")} />
        </Widget>
      </section>
    </>
  );
}

function Widget({ title, span = 1, children }) {
  return (
    <div className="widget" style={{ gridColumn: `span ${span}` }}>
      <div className="widget-head">{title}</div>
      <div className="widget-body">{children}</div>
    </div>
  );
}

function RecentList({ rows, meta }) {
  const recent = useMemo(() => {
    const when = (r) => new Date(r.time_of_report || r.created_at || 0);
    return [...rows].sort((a, b) => when(b) - when(a)).slice(0, 6);
  }, [rows]);

  if (!recent.length) return <div className="chart-empty">No complaints filed yet</div>;

  const label = (r) => {
    const stmt = r.user_statement;
    if (stmt && typeof stmt === "object") {
      const text = stmt.summary || stmt.english_summary || stmt.description || stmt.statement;
      if (text) return String(text);
    }
    return primaryValue(r, meta);
  };

  return (
    <ul className="recent">
      {recent.map((r, i) => (
        <li key={r.id ?? i}>
          <span className="recent-main">{label(r)}</span>
          <span className="recent-meta">
            {r.severity && <span className={`tag sev-${r.severity}`}>{r.severity}</span>}
            {r.case_status && <span className="tag">{String(r.case_status).replace(/_/g, " ")}</span>}
            {r.amount != null && <span className="tag amount">₹{Number(r.amount).toLocaleString("en-IN")}</span>}
            {(r.time_of_report || r.created_at) && (
              <span className="muted">{new Date(r.time_of_report || r.created_at).toLocaleDateString()}</span>
            )}
          </span>
        </li>
      ))}
    </ul>
  );
}

function KeyGate({ onSaved, error, loading }) {
  const [value, setValue] = useState(getAdminKey());
  return (
    <div className="gate">
      <div className="gate-card">
        <div className="shield big">🛡️</div>
        <h1>FinGuard Central</h1>
        <p className="muted">Enter the admin API key to open the operations dashboard.</p>
        <input
          className="search"
          type="password"
          placeholder="ADMIN_API_KEY"
          value={value}
          onChange={(e) => setValue(e.target.value)}
          onKeyDown={(e) => e.key === "Enter" && (setAdminKey(value), onSaved())}
        />
        <button
          className="btn primary"
          disabled={loading || !value}
          onClick={() => {
            setAdminKey(value);
            onSaved();
          }}
        >
          {loading ? "Connecting…" : "Unlock dashboard"}
        </button>
        {error && <div className="gate-error">{error}</div>}
      </div>
    </div>
  );
}

function labelize(k) {
  return String(k).replace(/_/g, " ");
}
