package handlers

import (
	"encoding/json"
	"net/http"
	"regexp"
	"strings"

	"github.com/supabase-community/supabase-go"
)

// VerifyHandler backs the app-facing, unauthenticated identity-verification
// endpoint (POST /api/v1/verify_identity) used by ASE Layer 3 (IdentityWorker).
//
// It checks whether a sender (phone number / email / social profile) is present
// in the central fraud lists and, if so, tells the app to halt the pipeline.
type VerifyHandler struct {
	Client *supabase.Client
}

// verifyRequest mirrors the app's VerifySenderRequest (Gson emits camelCase).
type verifyRequest struct {
	SenderID string `json:"senderId"` // phone / email / profile handle
	Platform string `json:"platform"` // TELECOM | WHATSAPP | INSTAGRAM | GMAIL ...
	Type     string `json:"type"`     // CALL | SMS | SOCIAL_MEDIA | EMAIL
}

// verifyResponse mirrors the app's VerifySenderResponse.
type verifyResponse struct {
	IsFraud             bool    `json:"isFraud"`
	CentralSuspiciousID *string `json:"centralSuspiciousId"`
	Reason              *string `json:"reason"`
	RiskScore           int     `json:"riskScore"`
}

// Statuses that mean a listing is no longer an active threat.
var inactiveStatuses = map[string]bool{
	"resolved":       true,
	"false_positive": true,
	"dismissed":      true,
	"whitelisted":    true,
}

func (h *VerifyHandler) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "Method not allowed", http.StatusMethodNotAllowed)
		return
	}

	var req verifyRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		http.Error(w, "Invalid request body", http.StatusBadRequest)
		return
	}

	sender := strings.TrimSpace(req.SenderID)
	if sender == "" {
		http.Error(w, "Missing senderId", http.StatusBadRequest)
		return
	}

	match := h.lookup(strings.ToUpper(req.Type), sender)

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(buildResponse(match))
}

// lookup selects the right fraud list from the message type and returns the first
// matching row (or nil). Unknown/other types fall back to trying every list.
func (h *VerifyHandler) lookup(msgType, sender string) map[string]interface{} {
	switch msgType {
	case "CALL", "SMS":
		return h.matchNumber(sender)
	case "EMAIL":
		return h.matchColumn("suspicious_emails", "email", sender)
	case "SOCIAL_MEDIA":
		return h.matchProfile(sender)
	default:
		if m := h.matchNumber(sender); m != nil {
			return m
		}
		if m := h.matchColumn("suspicious_emails", "email", sender); m != nil {
			return m
		}
		return h.matchProfile(sender)
	}
}

var nonDigits = regexp.MustCompile(`\D`)

// matchNumber tries an exact match, then a digits-only variant so "+91 98765 43210"
// and "9876543210" resolve to the same listing.
func (h *VerifyHandler) matchNumber(sender string) map[string]interface{} {
	if m := h.matchColumn("suspicious_numbers", "mobile_number", sender); m != nil {
		return m
	}
	digits := nonDigits.ReplaceAllString(sender, "")
	if digits != "" && digits != sender {
		if m := h.matchColumn("suspicious_numbers", "mobile_number", digits); m != nil {
			return m
		}
	}
	return nil
}

// matchProfile checks the several identifier columns a social profile can be keyed on.
func (h *VerifyHandler) matchProfile(sender string) map[string]interface{} {
	for _, col := range []string{"profile_url", "username", "profile_platform_id", "display_name"} {
		if m := h.matchColumn("suspicious_profiles", col, sender); m != nil {
			return m
		}
	}
	return nil
}

func (h *VerifyHandler) matchColumn(table, column, value string) map[string]interface{} {
	var rows []map[string]interface{}
	_, err := h.Client.From(table).Select("*", "exact", false).Eq(column, value).ExecuteTo(&rows)
	if err != nil || len(rows) == 0 {
		return nil
	}
	return rows[0]
}

func buildResponse(row map[string]interface{}) verifyResponse {
	if row == nil {
		reason := "not_found"
		return verifyResponse{IsFraud: false, CentralSuspiciousID: nil, Reason: &reason, RiskScore: 0}
	}

	status := strings.ToLower(asString(row["status"]))
	isFraud := !inactiveStatuses[status] // active/blocked/etc. => still a live threat

	id := asString(row["id"])
	var idPtr *string
	if id != "" {
		idPtr = &id
	}

	reason := asString(row["category"])
	if reason == "" {
		reason = asString(row["risk_level"])
	}
	if reason == "" {
		reason = "listed_in_central_fraud_db"
	}

	return verifyResponse{
		IsFraud:             isFraud,
		CentralSuspiciousID: idPtr,
		Reason:              &reason,
		RiskScore:           asInt(row["risk_score"]),
	}
}

func asString(v interface{}) string {
	if s, ok := v.(string); ok {
		return s
	}
	return ""
}

func asInt(v interface{}) int {
	switch n := v.(type) {
	case float64:
		return int(n)
	case int:
		return n
	case int64:
		return int(n)
	}
	return 0
}
