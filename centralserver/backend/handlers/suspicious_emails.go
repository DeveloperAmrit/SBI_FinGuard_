package handlers

import (
	"encoding/json"
	"net/http"

	"github.com/supabase-community/supabase-go"
)

type SuspiciousEmailHandler struct {
	Client *supabase.Client
}

func (h *SuspiciousEmailHandler) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		h.getEmails(w, r)
	case http.MethodPost:
		h.createEmail(w, r)
	case http.MethodPut:
		h.updateEmail(w, r)
	case http.MethodDelete:
		h.deleteEmail(w, r)
	default:
		http.Error(w, "Method not allowed", http.StatusMethodNotAllowed)
	}
}

func (h *SuspiciousEmailHandler) getEmails(w http.ResponseWriter, r *http.Request) {
	var result []map[string]interface{}
	var err error

	id := r.URL.Query().Get("id")
	if id != "" {
		_, err = h.Client.From("suspicious_emails").Select("*", "exact", false).Eq("id", id).ExecuteTo(&result)
	} else {
		_, err = h.Client.From("suspicious_emails").Select("*", "exact", false).ExecuteTo(&result)
	}

	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(result)
}

func (h *SuspiciousEmailHandler) createEmail(w http.ResponseWriter, r *http.Request) {
	var body map[string]interface{}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		http.Error(w, "Invalid request body", http.StatusBadRequest)
		return
	}

	var result []map[string]interface{}
	_, err := h.Client.From("suspicious_emails").Insert(body, false, "", "", "exact").ExecuteTo(&result)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusCreated)
	json.NewEncoder(w).Encode(result)
}

func (h *SuspiciousEmailHandler) updateEmail(w http.ResponseWriter, r *http.Request) {
	id := r.URL.Query().Get("id")
	if id == "" {
		http.Error(w, "Missing email id parameter", http.StatusBadRequest)
		return
	}

	var body map[string]interface{}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		http.Error(w, "Invalid request body", http.StatusBadRequest)
		return
	}

	var result []map[string]interface{}
	_, err := h.Client.From("suspicious_emails").Update(body, "", "exact").Eq("id", id).ExecuteTo(&result)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(result)
}

func (h *SuspiciousEmailHandler) deleteEmail(w http.ResponseWriter, r *http.Request) {
	id := r.URL.Query().Get("id")
	if id == "" {
		http.Error(w, "Missing email id parameter", http.StatusBadRequest)
		return
	}

	var result []map[string]interface{}
	_, err := h.Client.From("suspicious_emails").Delete("", "exact").Eq("id", id).ExecuteTo(&result)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(result)
}
