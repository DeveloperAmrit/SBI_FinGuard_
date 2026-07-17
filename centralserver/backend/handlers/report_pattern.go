package handlers

import (
	"encoding/json"
	"net/http"
	"strings"

	"github.com/supabase-community/supabase-go"
)

// ReportPatternHandler backs the app-facing, unauthenticated POE pattern-report
// endpoint (POST /api/v1/report_pattern). It is the real target for the app's
// CentralReportingClient: when the POE confirms a complex fraud campaign
// (e.g. DIGITAL_ARREST), the device sends ANONYMISED metadata here so the
// community fraud intelligence (dashboard `frauds_described`) is updated.
//
// Privacy: the app sends NO raw message text, NO plaintext phone/email, and NO
// absolute timestamps — sender ids arrive already SHA-256 hashed and the time
// window is relative. This handler simply persists what it receives.
//
// Public by design (mirrors /api/v1/complaints): no JWT/device flow yet, so
// user_id / device_id FKs are left null and the raw device id is kept in JSONB.
type ReportPatternHandler struct {
	Client *supabase.Client
}

// reportPatternRequest mirrors the app's ReportPatternRequest (Gson camelCase).
type reportPatternRequest struct {
	PatternType         string   `json:"patternType"`         // e.g. DIGITAL_ARREST
	Severity            string   `json:"severity"`            // LOW | MEDIUM | HIGH | CRITICAL
	Confidence          float64  `json:"confidence"`          // 0.0 – 1.0
	Platforms           []string `json:"platforms"`           // ["CALL","SMS",...]
	HashedSenderIds     []string `json:"hashedSenderIds"`     // SHA-256 hex, one-way
	DurationMs          int64    `json:"durationMs"`          // relative time span of the campaign
	CloudVerdict        string   `json:"cloudVerdict"`        // FRAUD | SAFE | UNCERTAIN | "" (optional)
	DeviceID            string   `json:"deviceId"`            // stable per-install id (metadata only)
}

func (h *ReportPatternHandler) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "Method not allowed", http.StatusMethodNotAllowed)
		return
	}

	var req reportPatternRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		http.Error(w, "Invalid request body", http.StatusBadRequest)
		return
	}

	if strings.TrimSpace(req.PatternType) == "" {
		http.Error(w, "Missing patternType", http.StatusBadRequest)
		return
	}

	reference := generateComplaintRef()

	statement := pruneEmpty(map[string]interface{}{
		"evidence":      "anonymized POE pattern report",
		"pattern_type":  req.PatternType,
		"cloud_verdict": req.CloudVerdict,
	})
	statement["confidence"] = req.Confidence
	if req.DurationMs > 0 {
		statement["time_window_relative_ms"] = req.DurationMs
	}

	context := pruneEmpty(map[string]interface{}{
		"pattern_type": req.PatternType,
		"source":       "poe_pattern_report",
		"device_id":    req.DeviceID,
	})
	if len(req.Platforms) > 0 {
		context["platforms"] = req.Platforms
	}

	criminal := map[string]interface{}{
		"hashed_sender_ids": req.HashedSenderIds,
		"sender_count":      len(req.HashedSenderIds),
	}

	row := map[string]interface{}{
		"fraud_connection_id": reference,
		"severity":            normalizeSeverity(req.Severity),
		"user_statement":      statement,
		"context":             context,
		"criminal_info":       criminal,
	}
	if ip := clientIP(r); ip != "" {
		row["ipv4_address"] = ip
	}

	var result []map[string]interface{}
	_, err := h.Client.From("frauds_described").Insert(row, false, "", "", "exact").ExecuteTo(&result)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusCreated)
	json.NewEncoder(w).Encode(map[string]interface{}{
		"referenceId": reference,
		"status":      "RECEIVED",
	})
}

// normalizeSeverity maps the app's severity to the frauds_described CHECK values
// ('low','medium','high','critical'), defaulting to 'medium'.
func normalizeSeverity(s string) string {
	switch strings.ToLower(strings.TrimSpace(s)) {
	case "critical":
		return "critical"
	case "high":
		return "high"
	case "low":
		return "low"
	case "medium":
		return "medium"
	default:
		return "medium"
	}
}
