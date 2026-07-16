package middleware

import (
	"fmt"
	"net/http"
	"strings"

	"github.com/golang-jwt/jwt/v5"
	"github.com/supabase-community/supabase-go"
)

// AuthAndDeviceMiddleware verifies the JWT token and checks if the device is valid, trusted, and active.
func AuthAndDeviceMiddleware(client *supabase.Client, jwtSecret string, next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		// 1. Get and validate Authorization header
		authHeader := r.Header.Get("Authorization")
		if authHeader == "" || !strings.HasPrefix(authHeader, "Bearer ") {
			http.Error(w, "Missing or invalid Authorization header", http.StatusUnauthorized)
			return
		}
		tokenString := strings.TrimPrefix(authHeader, "Bearer ")

		// 2. Extract Device ID from request
		// Assuming the mobile app sends the current device ID in a custom header
		deviceID := r.Header.Get("X-Device-ID")
		if deviceID == "" {
			http.Error(w, "Missing X-Device-ID header", http.StatusBadRequest)
			return
		}

		// 3. Verify JWT Token using Supabase JWT Secret
		token, err := jwt.Parse(tokenString, func(token *jwt.Token) (interface{}, error) {
			// Validate the alg is what we expect
			if _, ok := token.Method.(*jwt.SigningMethodHMAC); !ok {
				return nil, fmt.Errorf("unexpected signing method: %v", token.Header["alg"])
			}
			return []byte(jwtSecret), nil
		})

		if err != nil || !token.Valid {
			http.Error(w, "Invalid JWT token", http.StatusUnauthorized)
			return
		}

		// 4. Extract user_id (sub) from JWT claims
		claims, ok := token.Claims.(jwt.MapClaims)
		if !ok {
			http.Error(w, "Invalid JWT claims", http.StatusUnauthorized)
			return
		}

		userID, ok := claims["sub"].(string)
		if !ok || userID == "" {
			http.Error(w, "Invalid user ID in token", http.StatusUnauthorized)
			return
		}

		// 5. Verify Device validity in Supabase
		var result []map[string]interface{}
		
		// Query the `user_devices` table corresponding to the user and device.
		// Constraints: id match, user_id match, is_trusted == true, is_active == true
		_, err = client.From("user_devices").
			Select("*", "exact", false).
			Eq("id", deviceID).
			Eq("user_id", userID).
			Eq("is_trusted", "true").
			Eq("is_active", "true").
			ExecuteTo(&result)

		if err != nil {
			http.Error(w, "Error validating device with database", http.StatusInternalServerError)
			return
		}

		if len(result) == 0 {
			http.Error(w, "Device is not trusted, inactive, or not registered", http.StatusForbidden)
			return
		}

		// 6. Request is Validated, proceed to actual handler
		// Optional: you can inject userID and deviceID into request context here
		next.ServeHTTP(w, r)
	})
}
