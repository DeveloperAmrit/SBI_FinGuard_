package main

import (
	"log"
	"net/http"
	"os"

	"centralserver/handlers"
	"centralserver/middleware"

	"github.com/joho/godotenv"
	"github.com/rs/cors"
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

	// User Devices CRUD Handlers (protected)
	userDeviceHandler := &handlers.UserDeviceHandler{Client: client}
	mux.Handle("/api/user-devices", middleware.AuthAndDeviceMiddleware(client, jwtSecret, userDeviceHandler))

	// Suspicious Profiles CRUD Handlers (protected)
	suspiciousProfileHandler := &handlers.SuspiciousProfileHandler{Client: client}
	mux.Handle("/api/suspicious-profiles", middleware.AuthAndDeviceMiddleware(client, jwtSecret, suspiciousProfileHandler))

	// Suspicious URLs CRUD Handlers (protected)
	suspiciousUrlHandler := &handlers.SuspiciousUrlHandler{Client: client}
	mux.Handle("/api/suspicious-urls", middleware.AuthAndDeviceMiddleware(client, jwtSecret, suspiciousUrlHandler))

	// Suspicious Numbers CRUD Handlers (protected)
	suspiciousNumberHandler := &handlers.SuspiciousNumberHandler{Client: client}
	mux.Handle("/api/suspicious-numbers", middleware.AuthAndDeviceMiddleware(client, jwtSecret, suspiciousNumberHandler))

	// Suspicious APKs CRUD Handlers (protected)
	suspiciousApkHandler := &handlers.SuspiciousApkHandler{Client: client}
	mux.Handle("/api/suspicious-apks", middleware.AuthAndDeviceMiddleware(client, jwtSecret, suspiciousApkHandler))

	// Frauds Described CRUD Handlers (protected)
	fraudDescribedHandler := &handlers.FraudDescribedHandler{Client: client}
	mux.Handle("/api/frauds-described", middleware.AuthAndDeviceMiddleware(client, jwtSecret, fraudDescribedHandler))

	// NAE Stories CRUD Handlers (protected)
	naeStoryHandler := &handlers.NaeStoryHandler{Client: client}
	mux.Handle("/api/nae-stories", middleware.AuthAndDeviceMiddleware(client, jwtSecret, naeStoryHandler))

	// NAE Questions CRUD Handlers (protected)
	naeQuestionHandler := &handlers.NaeQuestionHandler{Client: client}
	mux.Handle("/api/nae-questions", middleware.AuthAndDeviceMiddleware(client, jwtSecret, naeQuestionHandler))

	port := os.Getenv("PORT")
	if port == "" {
		port = "8080"
	}

	// Setup CORS: Allow all origins and methods for now
	c := cors.New(cors.Options{
		AllowedOrigins:   []string{"*"},
		AllowedMethods:   []string{"GET", "POST", "PUT", "DELETE", "OPTIONS"},
		AllowedHeaders:   []string{"*"},
		AllowCredentials: true,
	})

	handler := c.Handler(mux)

	log.Printf("Central Server Manager (CSM) listening on port %s", port)
	// Railway provides PORT or we fallback to 8080.
	// Bind to 0.0.0.0 for Railway to easily route requests.
	bindAddr := "0.0.0.0:" + port
	log.Fatal(http.ListenAndServe(bindAddr, handler))
}
