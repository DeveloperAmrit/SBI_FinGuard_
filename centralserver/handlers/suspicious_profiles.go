package handlers

import (
	"encoding/json"
	"net/http"

	"github.com/supabase-community/supabase-go"
)

type SuspiciousProfileHandler struct {
	Client *supabase.Client
}

func (h *SuspiciousProfileHandler) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		h.getProfiles(w, r)
	case http.MethodPost:
		h.createProfile(w, r)
	case http.MethodPut:
		h.updateProfile(w, r)
	case http.MethodDelete:
		h.deleteProfile(w, r)
	default:
		http.Error(w, "Method not allowed", http.StatusMethodNotAllowed)
	}
}

func (h *SuspiciousProfileHandler) getProfiles(w http.ResponseWriter, r *http.Request) {
	var result []map[string]interface{}
	var err error

	id := r.URL.Query().Get("id")
	if id != "" {
		_, err = h.Client.From("suspicious_profiles").Select("*", "exact", false).Eq("id", id).ExecuteTo(&result)
	} else {
		_, err = h.Client.From("suspicious_profiles").Select("*", "exact", false).ExecuteTo(&result)
	}

	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(result)
}

func (h *SuspiciousProfileHandler) createProfile(w http.ResponseWriter, r *http.Request) {
	var body map[string]interface{}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		http.Error(w, "Invalid request body", http.StatusBadRequest)
		return
	}

	var result []map[string]interface{}
	_, err := h.Client.From("suspicious_profiles").Insert(body, false, "", "", "exact").ExecuteTo(&result)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusCreated)
	json.NewEncoder(w).Encode(result)
}

func (h *SuspiciousProfileHandler) updateProfile(w http.ResponseWriter, r *http.Request) {
	id := r.URL.Query().Get("id")
	if id == "" {
		http.Error(w, "Missing profile id parameter", http.StatusBadRequest)
		return
	}

	var body map[string]interface{}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		http.Error(w, "Invalid request body", http.StatusBadRequest)
		return
	}

	var result []map[string]interface{}
	_, err := h.Client.From("suspicious_profiles").Update(body, "", "exact").Eq("id", id).ExecuteTo(&result)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(result)
}

func (h *SuspiciousProfileHandler) deleteProfile(w http.ResponseWriter, r *http.Request) {
	id := r.URL.Query().Get("id")
	if id == "" {
		http.Error(w, "Missing profile id parameter", http.StatusBadRequest)
		return
	}

	var result []map[string]interface{}
	_, err := h.Client.From("suspicious_profiles").Delete("", "exact").Eq("id", id).ExecuteTo(&result)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(result)
}
