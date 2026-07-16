import React from "react";

// Lightweight, dependency-free charts drawn with inline SVG so the dashboard
// stays fast and has no chart-library install to break.

export function BarChart({ data, accent = "#38bdf8", height = 180 }) {
  const max = Math.max(1, ...data.map((d) => d.value));
  if (!data.length) return <Empty />;
  return (
    <div className="bars-h">
      {data.map((d) => (
        <div className="bar-row" key={d.label} title={`${d.label}: ${d.value}`}>
          <span className="bar-label">{d.label}</span>
          <div className="bar-track">
            <div
              className="bar-fill"
              style={{ width: `${(d.value / max) * 100}%`, background: accent }}
            />
          </div>
          <span className="bar-value">{d.value.toLocaleString()}</span>
        </div>
      ))}
    </div>
  );
}

export function Sparkline({ data, accent = "#38bdf8", height = 120 }) {
  if (!data.length) return <Empty />;
  const w = 640;
  const h = height;
  const pad = 8;
  const max = Math.max(1, ...data.map((d) => d.value));
  const stepX = (w - pad * 2) / Math.max(1, data.length - 1);
  const points = data.map((d, i) => {
    const x = pad + i * stepX;
    const y = h - pad - (d.value / max) * (h - pad * 2);
    return [x, y];
  });
  const line = points.map((p) => p.join(",")).join(" ");
  const area = `${pad},${h - pad} ${line} ${w - pad},${h - pad}`;
  const total = data.reduce((a, b) => a + b.value, 0);

  return (
    <div>
      <svg viewBox={`0 0 ${w} ${h}`} className="spark" preserveAspectRatio="none">
        <defs>
          <linearGradient id="spark-grad" x1="0" x2="0" y1="0" y2="1">
            <stop offset="0%" stopColor={accent} stopOpacity="0.35" />
            <stop offset="100%" stopColor={accent} stopOpacity="0" />
          </linearGradient>
        </defs>
        <polygon points={area} fill="url(#spark-grad)" />
        <polyline
          points={line}
          fill="none"
          stroke={accent}
          strokeWidth="2.5"
          strokeLinejoin="round"
          strokeLinecap="round"
        />
      </svg>
      <div className="spark-axis">
        <span>{data[0]?.label}</span>
        <span className="muted">{total.toLocaleString()} total</span>
        <span>{data[data.length - 1]?.label}</span>
      </div>
    </div>
  );
}

export function Donut({ data, size = 160 }) {
  const total = data.reduce((a, b) => a + b.value, 0);
  if (!total) return <Empty />;
  const r = size / 2 - 14;
  const c = 2 * Math.PI * r;
  let offset = 0;
  const palette = ["#f87171", "#fb923c", "#facc15", "#34d399", "#38bdf8", "#a78bfa"];
  return (
    <div className="donut-wrap">
      <svg viewBox={`0 0 ${size} ${size}`} width={size} height={size}>
        <g transform={`translate(${size / 2},${size / 2}) rotate(-90)`}>
          {data.map((d, i) => {
            const frac = d.value / total;
            const dash = frac * c;
            const seg = (
              <circle
                key={d.label}
                r={r}
                fill="none"
                stroke={palette[i % palette.length]}
                strokeWidth="16"
                strokeDasharray={`${dash} ${c - dash}`}
                strokeDashoffset={-offset}
              />
            );
            offset += dash;
            return seg;
          })}
        </g>
        <text x="50%" y="47%" textAnchor="middle" className="donut-total">
          {total.toLocaleString()}
        </text>
        <text x="50%" y="61%" textAnchor="middle" className="donut-sub">
          total
        </text>
      </svg>
      <ul className="legend">
        {data.map((d, i) => (
          <li key={d.label}>
            <span className="dot" style={{ background: palette[i % palette.length] }} />
            <span className="legend-label">{d.label}</span>
            <span className="legend-val">{d.value}</span>
          </li>
        ))}
      </ul>
    </div>
  );
}

function Empty() {
  return <div className="chart-empty">No data</div>;
}
