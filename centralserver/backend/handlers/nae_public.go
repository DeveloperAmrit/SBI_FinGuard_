package handlers

import (
	"encoding/json"
	"net/http"

	"github.com/supabase-community/supabase-go"
)

// NaePublicHandler backs the app-facing, unauthenticated NAE quiz endpoint
// (GET /api/v1/nae/quizzes) used by the FinGuard Learn Center.
//
// It returns the ACTIVE questions in the exact shape the app's Mcq model wants.
// The DB stores `correct_option` as 1-based (1..4); we convert it to the app's
// 0-based `correctOptionIndex` here so the client needs no mapping.
type NaePublicHandler struct {
	Client *supabase.Client
}

// naeQuizDTO mirrors the app's NaeQuizDto (Gson camelCase field names).
type naeQuizDTO struct {
	ID                 string   `json:"id"`
	Question           string   `json:"question"`
	Options            []string `json:"options"`
	CorrectOptionIndex int      `json:"correctOptionIndex"`
	Category           string   `json:"category,omitempty"`
	Difficulty         string   `json:"difficulty,omitempty"`
}

func (h *NaePublicHandler) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		http.Error(w, "Method not allowed", http.StatusMethodNotAllowed)
		return
	}

	var rows []map[string]interface{}
	if _, err := h.Client.From("nae_questions").Select("*", "exact", false).ExecuteTo(&rows); err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	quizzes := make([]naeQuizDTO, 0, len(rows))
	for _, row := range rows {
		// Only active questions (default true when the column is absent/null).
		if active, ok := row["is_active"].(bool); ok && !active {
			continue
		}

		options := toStringSlice(row["options"])
		// Skip malformed rows (the DB enforces exactly 4, but be defensive).
		if len(options) < 2 {
			continue
		}

		// correct_option is 1-based in the DB → convert to 0-based, and clamp.
		idx := toInt(row["correct_option"]) - 1
		if idx < 0 || idx >= len(options) {
			idx = 0
		}

		quizzes = append(quizzes, naeQuizDTO{
			ID:                 toString(row["id"]),
			Question:           toString(row["question"]),
			Options:            options,
			CorrectOptionIndex: idx,
			Category:           toString(row["category"]),
			Difficulty:         toString(row["difficulty"]),
		})
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(quizzes)
}

// ── small helpers (tolerant of Postgres/JSON type variance) ─────────────────

func toString(v interface{}) string {
	if s, ok := v.(string); ok {
		return s
	}
	return ""
}

func toInt(v interface{}) int {
	switch n := v.(type) {
	case float64:
		return int(n)
	case int:
		return n
	case int64:
		return int(n)
	case json.Number:
		i, _ := n.Int64()
		return int(i)
	}
	return 0
}

// toStringSlice handles a text[]/jsonb array arriving as []interface{} of strings.
func toStringSlice(v interface{}) []string {
	arr, ok := v.([]interface{})
	if !ok {
		return nil
	}
	out := make([]string, 0, len(arr))
	for _, item := range arr {
		if s, ok := item.(string); ok {
			out = append(out, s)
		}
	}
	return out
}
