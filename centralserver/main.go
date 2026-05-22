package main

import (
	"log"
	"net/http"
	"os"

	"centralserver/handlers"
	"centralserver/middleware"

	"github.com/joho/godotenv"
	"github.com/supabase-community/supabase-go"
)

func main() {
	// Load environment variables (.env file)
	_ = godotenv.Load()

	supabaseURL := os.Getenv("SUPABASE_URL")
	supabaseKey := os.Getenv("SUPABASE_SERVICE_ROLE_KEY")
	jwtSecret := os.Getenv("SUPABASE_JWT_SECRET")

	if supabaseURL == "" || supabaseKey == "" || jwtSecret == "" {
		log.Fatal("Missing required environment variables (SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY, SUPABASE_JWT_SECRET)")
	}

	// Initialize Supabase Client
	// Using Service Role Key to ensure we can read user_devices bypassing RLS if necessary,
	// or use Anon key if your RLS policies allow reading this table.
	client, err := supabase.NewClient(supabaseURL, supabaseKey, nil)
	if err != nil {
		log.Fatalf("cannot initialize supabase client: %v", err)
	}

	mux := http.NewServeMux()

	// Handler for unauthenticated routes
	mux.HandleFunc("/api/health", func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusOK)
		w.Write([]byte(`{"status": "ok"}`))
	})

	// Protected handler that requires the valid JWT and trusted device
	protectedHandler := http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusOK)
		w.Write([]byte(`{"message": "Success! Request is valid and device is trusted."}`))
	})

	// Wrap the protected handler with the AuthAndDeviceMiddleware
	mux.Handle("/api/protected", middleware.AuthAndDeviceMiddleware(client, jwtSecret, protectedHandler))

	// User CRUD Handlers (protected)
	userHandler := &handlers.UserHandler{Client: client}
	mux.Handle("/api/users", middleware.AuthAndDeviceMiddleware(client, jwtSecret, userHandler))

	port := os.Getenv("PORT")
	if port == "" {
		port = "8080"
	}

	log.Printf("Central Server Manager (CSM) listening on port %s", port)
	log.Fatal(http.ListenAndServe(":"+port, mux))
}
