package handlers

import (
	"encoding/json"
	"net/http"

	"github.com/supabase-community/supabase-go"
)

type UserDeviceHandler struct {
	Client *supabase.Client
}

func (h *UserDeviceHandler) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet:
		h.getDevices(w, r)
	case http.MethodPost:
		h.createDevice(w, r)
	case http.MethodPut:
		h.updateDevice(w, r)
	case http.MethodDelete:
		h.deleteDevice(w, r)
	default:
		http.Error(w, "Method not allowed", http.StatusMethodNotAllowed)
	}
}

func (h *UserDeviceHandler) getDevices(w http.ResponseWriter, r *http.Request) {
	var result []map[string]interface{}
	var err error

	id := r.URL.Query().Get("id")
	if id != "" {
		_, err = h.Client.From("user_devices").Select("*", "exact", false).Eq("id", id).ExecuteTo(&result)
	} else {
		_, err = h.Client.From("user_devices").Select("*", "exact", false).ExecuteTo(&result)
	}

	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(result)
}

func (h *UserDeviceHandler) createDevice(w http.ResponseWriter, r *http.Request) {
	var body map[string]interface{}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		http.Error(w, "Invalid request body", http.StatusBadRequest)
		return
	}

	var result []map[string]interface{}
	_, err := h.Client.From("user_devices").Insert(body, false, "", "", "exact").ExecuteTo(&result)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusCreated)
	json.NewEncoder(w).Encode(result)
}

func (h *UserDeviceHandler) updateDevice(w http.ResponseWriter, r *http.Request) {
	id := r.URL.Query().Get("id")
	if id == "" {
		http.Error(w, "Missing device id parameter", http.StatusBadRequest)
		return
	}

	var body map[string]interface{}
	if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
		http.Error(w, "Invalid request body", http.StatusBadRequest)
		return
	}

	var result []map[string]interface{}
	_, err := h.Client.From("user_devices").Update(body, "", "exact").Eq("id", id).ExecuteTo(&result)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(result)
}

func (h *UserDeviceHandler) deleteDevice(w http.ResponseWriter, r *http.Request) {
	id := r.URL.Query().Get("id")
	if id == "" {
		http.Error(w, "Missing device id parameter", http.StatusBadRequest)
		return
	}

	var result []map[string]interface{}
	_, err := h.Client.From("user_devices").Delete("", "exact").Eq("id", id).ExecuteTo(&result)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(result)
}
