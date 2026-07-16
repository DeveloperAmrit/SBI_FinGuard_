package handlers

import (
	"encoding/json"
	"fmt"
	"math/rand"
	"net"
	"net/http"
	"regexp"
	"strconv"
	"strings"

	"github.com/supabase-community/supabase-go"
)

// ComplaintHandler backs the app-facing, unauthenticated complaint endpoint
// (POST /api/v1/complaints). It accepts the mobile app's FileComplaintRequest
// shape (camelCase JSON) and persists it into the `frauds_described` table.
//
// This endpoint is intentionally public: the chatbot files complaints before the
// JWT/device auth flow exists. Because `frauds_described.user_id` / `device_id`
// carry foreign keys to registered rows, we do NOT set them here — the raw device
// id is preserved inside the `context` JSONB instead, so nothing violates an FK.
type ComplaintHandler struct {
	Client *supabase.Client
}

// complaintRequest mirrors the app's FileComplaintRequest (Gson emits camelCase).
type complaintRequest struct {
	VictimName        string `json:"victimName"`
	ContactNumber     string `json:"contactNumber"`
	IncidentType      string `json:"incidentType"`
	AmountInr         string `json:"amountInr"`
	ScammerIdentifier string `json:"scammerIdentifier"`
	Channel           string `json:"channel"`
	IncidentDatetime  string `json:"incidentDatetime"`
	AccountLast4      string `json:"accountLast4"`
	Description       string `json:"description"`
	EnglishSummary    string `json:"englishSummary"`
	DeviceID          string `json:"deviceId"`
}

func (h *ComplaintHandler) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "Method not allowed", http.StatusMethodNotAllowed)
		return
	}

	var req complaintRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		http.Error(w, "Invalid request body", http.StatusBadRequest)
		return
	}

	reference := generateComplaintRef()

	// Build the JSONB payloads, omitting empty fields to keep rows clean.
	statement := pruneEmpty(map[string]interface{}{
		"description":       req.Description,
		"english_summary":   req.EnglishSummary,
		"victim_name":       req.VictimName,
		"contact_number":    req.ContactNumber,
		"incident_datetime": req.IncidentDatetime,
		"account_last4":     req.AccountLast4,
	})
	context := pruneEmpty(map[string]interface{}{
		"incident_type": req.IncidentType,
		"channel":       req.Channel,
		"device_id":     req.DeviceID,
		"source":        "chatbot_assistant",
	})
	criminal := pruneEmpty(map[string]interface{}{
		"scammer_identifier": req.ScammerIdentifier,
		"channel":            req.Channel,
	})

	row := map[string]interface{}{
		"fraud_connection_id": reference,
		"severity":            inferSeverity(req),
	}
	if len(statement) > 0 {
		row["user_statement"] = statement
	}
	if len(context) > 0 {
		row["context"] = context
	}
	if len(criminal) > 0 {
		row["criminal_info"] = criminal
	}
	if amt, ok := parseAmount(req.AmountInr); ok {
		row["amount"] = amt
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
		"complaintId": reference,
		"status":      "RECEIVED",
		"message": "Complaint received. Please also call the national cybercrime helpline 1930 " +
			"and report at cybercrime.gov.in as soon as possible.",
	})
}

// inferSeverity gives a coarse severity from the incident type / amount so the
// dashboard can triage. Falls back to the DB default ('medium') otherwise.
func inferSeverity(req complaintRequest) string {
	t := strings.ToUpper(req.IncidentType)
	switch {
	case strings.Contains(t, "DIGITAL_ARREST"), strings.Contains(t, "ARREST"):
		return "critical"
	case strings.Contains(t, "UNAUTHORIZED"), strings.Contains(t, "DEBIT"), strings.Contains(t, "ACCOUNT"):
		return "high"
	}
	if amt, ok := parseAmount(req.AmountInr); ok {
		switch {
		case amt >= 100000:
			return "critical"
		case amt >= 25000:
			return "high"
		case amt > 0:
			return "medium"
		}
	}
	return "medium"
}

var nonNumeric = regexp.MustCompile(`[^0-9.]`)

// parseAmount extracts a numeric rupee value from free-form text like "₹1,20,000".
func parseAmount(s string) (float64, bool) {
	if strings.TrimSpace(s) == "" {
		return 0, false
	}
	cleaned := nonNumeric.ReplaceAllString(s, "")
	if cleaned == "" || cleaned == "." {
		return 0, false
	}
	v, err := strconv.ParseFloat(cleaned, 64)
	if err != nil {
		return 0, false
	}
	return v, true
}

// clientIP returns a valid IP string for the inet column, or "" if none.
func clientIP(r *http.Request) string {
	if xff := r.Header.Get("X-Forwarded-For"); xff != "" {
		first := strings.TrimSpace(strings.Split(xff, ",")[0])
		if net.ParseIP(first) != nil {
			return first
		}
	}
	host, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		host = r.RemoteAddr
	}
	if net.ParseIP(host) != nil {
		return host
	}
	return ""
}

func pruneEmpty(m map[string]interface{}) map[string]interface{} {
	out := make(map[string]interface{}, len(m))
	for k, v := range m {
		if s, ok := v.(string); ok && strings.TrimSpace(s) == "" {
			continue
		}
		if v == nil {
			continue
		}
		out[k] = v
	}
	return out
}

func generateComplaintRef() string {
	return fmt.Sprintf("FG-%06d", rand.Intn(900000)+100000)
}
