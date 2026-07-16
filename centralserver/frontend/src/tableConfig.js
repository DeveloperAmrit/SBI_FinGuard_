// Display metadata for each central-server table, aligned to the Supabase schema.
// The dashboard renders columns dynamically from the data, but this config drives
// ordering, labels, icons, accent colours, and which fields are "primary" (shown
// in cards / preferred columns). Anything not listed still renders.

export const TABLE_ORDER = [
  "suspicious_numbers",
  "suspicious_urls",
  "suspicious_emails",
  "suspicious_profiles",
  "suspicious_apks",
  "frauds_described",
  "users",
  "user_devices",
  "nae_stories",
  "nae_questions",
];

// Tables that represent a reported threat entry (share risk_score/risk_level).
export const THREAT_TABLES = [
  "suspicious_numbers",
  "suspicious_urls",
  "suspicious_emails",
  "suspicious_profiles",
  "suspicious_apks",
];

export const TABLE_META = {
  suspicious_numbers: {
    label: "Suspicious Numbers",
    singular: "number",
    icon: "☎️",
    accent: "#f87171",
    group: "threat",
    primary: ["mobile_number"],
    secondary: ["country_code", "telecom_provider", "risk_level", "risk_score", "category", "status", "report_count", "last_seen_at", "created_at"],
  },
  suspicious_urls: {
    label: "Suspicious URLs",
    singular: "URL",
    icon: "🔗",
    accent: "#fb923c",
    group: "threat",
    primary: ["url", "domain"],
    secondary: ["risk_level", "risk_score", "category", "status", "report_count", "last_seen_at", "created_at"],
  },
  suspicious_emails: {
    label: "Suspicious Emails",
    singular: "email",
    icon: "✉️",
    accent: "#fbbf24",
    group: "threat",
    primary: ["email", "domain"],
    secondary: ["risk_level", "risk_score", "category", "status", "report_count", "last_seen_at", "created_at"],
  },
  suspicious_profiles: {
    label: "Suspicious Profiles",
    singular: "profile",
    icon: "👤",
    accent: "#a78bfa",
    group: "threat",
    primary: ["display_name", "username", "profile_url"],
    secondary: ["platform", "risk_level", "risk_score", "category", "status", "report_count", "last_seen_at", "created_at"],
  },
  suspicious_apks: {
    label: "Suspicious APKs",
    singular: "APK",
    icon: "📦",
    accent: "#facc15",
    group: "threat",
    primary: ["app_name", "package_name"],
    secondary: ["apk_version", "developer_name", "source_store", "malware_family", "risk_level", "risk_score", "category", "status", "report_count", "created_at"],
  },
  frauds_described: {
    label: "Frauds Filed",
    singular: "complaint",
    icon: "🚨",
    accent: "#ef4444",
    group: "fraud",
    primary: ["fraud_connection_id", "id"],
    secondary: ["amount", "severity", "case_status", "ipv4_address", "time_of_fraud", "time_of_report", "created_at"],
  },
  users: {
    label: "Registered Users",
    singular: "user",
    icon: "👥",
    accent: "#38bdf8",
    group: "platform",
    primary: ["name", "mobile_number", "email"],
    secondary: ["gender", "age", "locality", "platform", "created_at"],
  },
  user_devices: {
    label: "Devices",
    singular: "device",
    icon: "📱",
    accent: "#22d3ee",
    group: "platform",
    primary: ["device_name", "platform"],
    secondary: ["is_trusted", "is_active", "is_biometric_enabled", "app_version", "last_login", "user_id", "created_at"],
  },
  nae_stories: {
    label: "Awareness Stories",
    singular: "story",
    icon: "📖",
    accent: "#34d399",
    group: "awareness",
    primary: ["title", "url"],
    secondary: ["source", "category", "risk_level", "language", "duration_seconds", "is_active", "created_at"],
  },
  nae_questions: {
    label: "Awareness Quiz",
    singular: "question",
    icon: "❓",
    accent: "#4ade80",
    group: "awareness",
    primary: ["question"],
    secondary: ["category", "difficulty", "language", "correct_option", "is_active", "created_at"],
  },
};

export function metaFor(table) {
  return (
    TABLE_META[table] || {
      label: prettify(table),
      singular: "row",
      icon: "📄",
      accent: "#94a3b8",
      group: "other",
      primary: [],
      secondary: [],
    }
  );
}

export function prettify(key) {
  return String(key)
    .replace(/_/g, " ")
    .replace(/\b\w/g, (c) => c.toUpperCase());
}
