package handlers

import (
	"encoding/json"
	"net/http"

	"github.com/supabase-community/supabase-go"
)

type SuspiciousUrlHandler struct {
	Client *supabase.Client
}

func (h *SuspiciousUrlHandler) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		h.getUrls(w, r)
	case http.MethodPost:
		h.createUrl(w, r)
	case http.MethodPut:
		h.updateUrl(w, r)
	case http.MethodDelete:
		h.deleteUrl(w, r)
	default:
		http.Error(w, "Method not allowed", http.StatusMethodNotAllowed)
	}
}

func (h *SuspiciousUrlHandler) getUrls(w http.ResponseWriter, r *http.Request) {
	var result []map[string]interface{}
	var err error

	id := r.URL.Query().Get("id")
	if id != "" {
		_, err = h.Client.From("suspicious_urls").Select("*", "exact", false).Eq("id", id).ExecuteTo(&result)
	} else {
		_, err = h.Client.From("suspicious_urls").Select("*", "exact", false).ExecuteTo(&result)
	}

	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(result)
}

func (h *SuspiciousUrlHandler) createUrl(w http.ResponseWriter, r *http.Request) {
	var body map[string]interface{}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		http.Error(w, "Invalid request body", http.StatusBadRequest)
		return
	}

	var result []map[string]interface{}
	_, err := h.Client.From("suspicious_urls").Insert(body, false, "", "", "exact").ExecuteTo(&result)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusCreated)
	json.NewEncoder(w).Encode(result)
}

func (h *SuspiciousUrlHandler) updateUrl(w http.ResponseWriter, r *http.Request) {
	id := r.URL.Query().Get("id")
	if id == "" {
		http.Error(w, "Missing url id parameter", http.StatusBadRequest)
		return
	}

	var body map[string]interface{}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		http.Error(w, "Invalid request body", http.StatusBadRequest)
		return
	}

	var result []map[string]interface{}
	_, err := h.Client.From("suspicious_urls").Update(body, "", "exact").Eq("id", id).ExecuteTo(&result)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(result)
}

func (h *SuspiciousUrlHandler) deleteUrl(w http.ResponseWriter, r *http.Request) {
	id := r.URL.Query().Get("id")
	if id == "" {
		http.Error(w, "Missing url id parameter", http.StatusBadRequest)
		return
	}

	var result []map[string]interface{}
	_, err := h.Client.From("suspicious_urls").Delete("", "exact").Eq("id", id).ExecuteTo(&result)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(result)
}
