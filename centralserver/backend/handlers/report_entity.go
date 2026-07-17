package handlers

import (
	"encoding/json"
	"net/http"
	"regexp"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/supabase-community/supabase-go"
)

// ReportEntityHandler backs the app-facing, unauthenticated community-report
// endpoint (POST /api/v1/report_entity). The chatbot ("report this number / link")
// calls it via ComplaintService.reportEntity.
//
// It classifies the reported identifier (phone number / email / URL / social
// profile) and upserts it into the matching `suspicious_*` list — the SAME lists
// that /api/v1/verify_identity reads — so a reported scammer is caught on the next
// ASE Layer-3 lookup. This closes the community feedback loop.
//
// Public by design (mirrors /api/v1/complaints): the app has no JWT/device flow
// yet, so `created_by` (FK to users) is left null and the raw device id is kept in
// `metadata` instead.
type ReportEntityHandler struct {
	Client *supabase.Client
}

// reportEntityRequest mirrors the app's ReportEntityRequest (Gson emits camelCase).
type reportEntityRequest struct {
	Identifier string `json:"identifier"` // scammer phone / email / URL / profile handle
	Channel    string `json:"channel"`    // SMS | CALL | WHATSAPP | INSTAGRAM | EMAIL | WEBSITE | UPI_APP | OTHER
	Category   string `json:"category"`   // optional scam category hint
	DeviceID   string `json:"deviceId"`   // stable per-install id (kept in metadata only)
}

func (h *ReportEntityHandler) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "Method not allowed", http.StatusMethodNotAllowed)
		return
	}

	var req reportEntityRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		http.Error(w, "Invalid request body", http.StatusBadRequest)
		return
	}

	identifier := strings.TrimSpace(req.Identifier)
	if identifier == "" {
		http.Error(w, "Missing identifier", http.StatusBadRequest)
		return
	}

	table, column, value := classifyEntity(identifier, req.Channel)
	category := req.Category
	if strings.TrimSpace(category) == "" {
		category = "user_reported"
	}

	listed, count, err := h.upsertListing(table, column, value, category, req.DeviceID)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	reference := generateComplaintRef()
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusCreated)
	json.NewEncoder(w).Encode(map[string]interface{}{
		"referenceId": reference,
		"listed":      listed,
		"table":       table,
		"reportCount": count,
		"message":     "Thanks — this report helps protect other users.",
	})
}

// upsertListing inserts a new suspicious_* row or, if the identifier is already
// listed, increments its report_count and refreshes last_seen_at. Returns the
// (listed, currentReportCount) after the write.
func (h *ReportEntityHandler) upsertListing(table, column, value, category, deviceID string) (bool, int, error) {
	// Look for an existing row (case-insensitive-ish exact match, same style as verify.go).
	var existing []map[string]interface{}
	_, err := h.Client.From(table).Select("*", "exact", false).Eq(column, value).ExecuteTo(&existing)
	if err != nil {
		return false, 0, err
	}

	now := time.Now().UTC().Format(time.RFC3339)

	if len(existing) > 0 {
		row := existing[0]
		id := asString(row["id"])
		count := asInt(row["report_count"]) + 1
		update := map[string]interface{}{
			"report_count": count,
			"last_seen_at": now,
			"status":       "active",
		}
		var updated []map[string]interface{}
		_, err := h.Client.From(table).Update(update, "", "exact").Eq("id", id).ExecuteTo(&updated)
		if err != nil {
			return false, 0, err
		}
		return true, count, nil
	}

	row := map[string]interface{}{
		"id":           uuid.NewString(),
		column:         value,
		"risk_score":   60,
		"risk_level":   "medium",
		"category":     category,
		"status":       "active",
		"report_count": 1,
		"metadata": pruneEmpty(map[string]interface{}{
			"source":    "chatbot_report",
			"device_id": deviceID,
		}),
	}
	// Populate the human-friendly secondary columns some tables expect.
	if table == "suspicious_urls" {
		row["domain"] = domainOf(value)
	}
	if table == "suspicious_profiles" {
		row["platform"] = "unknown"
		row["username"] = value
	}

	var inserted []map[string]interface{}
	_, err = h.Client.From(table).Insert(row, false, "", "", "exact").ExecuteTo(&inserted)
	if err != nil {
		return false, 0, err
	}
	return true, 1, nil
}

var (
	reEmail  = regexp.MustCompile(`^[^@\s]+@[^@\s]+\.[^@\s]+$`)
	reDigits = regexp.MustCompile(`^[+()\-\s0-9]{6,}$`)
)

// classifyEntity picks the target suspicious_* table + unique column for an
// identifier, using the channel as a hint and falling back to the identifier's
// own shape. Returns (table, column, normalizedValue).
func classifyEntity(identifier, channel string) (string, string, string) {
	id := strings.TrimSpace(identifier)
	ch := strings.ToUpper(strings.TrimSpace(channel))

	// Channel hints win when the identifier shape is ambiguous.
	switch ch {
	case "WEBSITE":
		return "suspicious_urls", "url", id
	case "EMAIL", "GMAIL":
		return "suspicious_emails", "email", strings.ToLower(id)
	case "WHATSAPP", "INSTAGRAM", "TELEGRAM", "FACEBOOK":
		if !reDigits.MatchString(id) {
			return "suspicious_profiles", "username", id
		}
	}

	switch {
	case strings.HasPrefix(strings.ToLower(id), "http://"),
		strings.HasPrefix(strings.ToLower(id), "https://"),
		strings.Contains(id, "/") && strings.Contains(id, "."):
		return "suspicious_urls", "url", id
	case reEmail.MatchString(id):
		return "suspicious_emails", "email", strings.ToLower(id)
	case reDigits.MatchString(id):
		return "suspicious_numbers", "mobile_number", id
	default:
		return "suspicious_profiles", "username", id
	}
}

// domainOf extracts a bare host from a URL-ish string for the suspicious_urls.domain
// column. Best-effort; returns "" if nothing usable.
func domainOf(u string) string {
	s := strings.ToLower(u)
	s = strings.TrimPrefix(s, "https://")
	s = strings.TrimPrefix(s, "http://")
	if i := strings.IndexAny(s, "/?#"); i >= 0 {
		s = s[:i]
	}
	return strings.TrimSpace(s)
}
