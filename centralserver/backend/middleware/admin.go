package middleware

import (
	"crypto/subtle"
	"net/http"
	"strings"
)

// AdminKeyMiddleware guards the read-only dashboard API with a shared admin key.
//
// The key may be supplied either as `X-Admin-Key: <key>` or as
// `Authorization: Bearer <key>`. If adminKey is empty the server is considered
// misconfigured and every request is rejected (fail closed) rather than exposing
// the whole database unauthenticated.
func AdminKeyMiddleware(adminKey string, next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if adminKey == "" {
			http.Error(w, "Admin API disabled: ADMIN_API_KEY is not configured", http.StatusServiceUnavailable)
			return
		}

		provided := r.Header.Get("X-Admin-Key")
		if provided == "" {
			if h := r.Header.Get("Authorization"); strings.HasPrefix(h, "Bearer ") {
				provided = strings.TrimPrefix(h, "Bearer ")
			}
		}

		// Constant-time comparison to avoid leaking the key via timing.
		if subtle.ConstantTimeCompare([]byte(provided), []byte(adminKey)) != 1 {
			http.Error(w, "Invalid or missing admin key", http.StatusUnauthorized)
			return
		}

		next.ServeHTTP(w, r)
	})
}
