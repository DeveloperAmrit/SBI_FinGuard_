package handlers

import (
	"encoding/json"
	"net/http"
	"sync"
	"time"

	"github.com/supabase-community/supabase-go"
)

// AdminHandler exposes read-only, aggregated views of every central-server table
// for the operations dashboard. It never mutates data.
type AdminHandler struct {
	Client *supabase.Client
}

// adminTables is the canonical list of tables surfaced on the dashboard.
var adminTables = []string{
	"suspicious_numbers",
	"suspicious_urls",
	"suspicious_emails",
	"suspicious_profiles",
	"suspicious_apks",
	"frauds_described",
	"nae_stories",
	"nae_questions",
	"users",
	"user_devices",
}

// ServeHTTP routes GET /api/admin/dashboard (everything) and
// GET /api/admin/table?name=<table> (a single table).
func (h *AdminHandler) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		http.Error(w, "Method not allowed", http.StatusMethodNotAllowed)
		return
	}

	name := r.URL.Query().Get("name")
	if name != "" {
		h.serveTable(w, name)
		return
	}
	h.serveDashboard(w)
}

// fetchTable pulls every row from a table. Errors are returned so the caller can
// decide whether to fail the whole request or report per-table.
func (h *AdminHandler) fetchTable(table string) ([]map[string]interface{}, error) {
	var rows []map[string]interface{}
	_, err := h.Client.From(table).Select("*", "exact", false).ExecuteTo(&rows)
	if rows == nil {
		rows = []map[string]interface{}{}
	}
	return rows, err
}

func (h *AdminHandler) serveTable(w http.ResponseWriter, name string) {
	allowed := false
	for _, t := range adminTables {
		if t == name {
			allowed = true
			break
		}
	}
	if !allowed {
		http.Error(w, "Unknown table", http.StatusBadRequest)
		return
	}

	rows, err := h.fetchTable(name)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(map[string]interface{}{
		"table": name,
		"count": len(rows),
		"rows":  rows,
	})
}

// serveDashboard returns every table plus a small set of headline metrics in a
// single payload so the frontend can render without a waterfall of requests.
func (h *AdminHandler) serveDashboard(w http.ResponseWriter) {
	type tableResult struct {
		rows []map[string]interface{}
		err  error
	}

	results := make(map[string]tableResult, len(adminTables))
	var mu sync.Mutex
	var wg sync.WaitGroup

	for _, t := range adminTables {
		wg.Add(1)
		go func(table string) {
			defer wg.Done()
			rows, err := h.fetchTable(table)
			mu.Lock()
			results[table] = tableResult{rows: rows, err: err}
			mu.Unlock()
		}(t)
	}
	wg.Wait()

	tables := make(map[string][]map[string]interface{}, len(adminTables))
	counts := make(map[string]int, len(adminTables))
	errors := make(map[string]string)

	for _, t := range adminTables {
		res := results[t]
		tables[t] = res.rows
		counts[t] = len(res.rows)
		if res.err != nil {
			errors[t] = res.err.Error()
		}
	}

	payload := map[string]interface{}{
		"generatedAt": time.Now().UTC().Format(time.RFC3339),
		"counts":      counts,
		"tables":      tables,
	}
	if len(errors) > 0 {
		payload["errors"] = errors
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(payload)
}
