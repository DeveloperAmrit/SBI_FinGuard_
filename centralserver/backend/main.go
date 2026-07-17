package main

import (
	"log"
	"net/http"
	"os"
	"path/filepath"

	"centralserver/handlers"
	"centralserver/middleware"

	"github.com/joho/godotenv"
	"github.com/rs/cors"
	"github.com/supabase-community/supabase-go"
)

// spaFileServer serves static assets from dir and falls back to index.html for
// any path that doesn't map to a real file, so client-side routing works.
func spaFileServer(dir string) http.Handler {
	fs := http.FileServer(http.Dir(dir))
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		path := filepath.Join(dir, filepath.Clean(r.URL.Path))
		if info, err := os.Stat(path); err != nil || info.IsDir() {
			http.ServeFile(w, r, filepath.Join(dir, "index.html"))
			return
		}
		fs.ServeHTTP(w, r)
	})
}

func main() {
	// Load environment variables (.env file)
	_ = godotenv.Load()

	supabaseURL := os.Getenv("SUPABASE_URL")
	supabaseKey := os.Getenv("SUPABASE_SERVICE_ROLE_KEY")
	jwtSecret := os.Getenv("SUPABASE_JWT_SECRET")
	adminKey := os.Getenv("ADMIN_API_KEY")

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

	// App-facing complaint intake (public — the chatbot files complaints before
	// the JWT/device auth flow exists). Maps FileComplaintRequest -> frauds_described.
	complaintHandler := &handlers.ComplaintHandler{Client: client}
	mux.Handle("/api/v1/complaints", complaintHandler)

	// App-facing identity verification (public — ASE Layer 3 checks senders against
	// the central fraud lists). Backs CentralServerApi.verifySender().
	verifyHandler := &handlers.VerifyHandler{Client: client}
	mux.Handle("/api/v1/verify_identity", verifyHandler)

	// App-facing community report (public — the chatbot reports a scammer number /
	// link / profile). Upserts into the suspicious_* lists that verify_identity
	// reads, closing the feedback loop. Backs CentralServerApi.reportEntity().
	reportEntityHandler := &handlers.ReportEntityHandler{Client: client}
	mux.Handle("/api/v1/report_entity", reportEntityHandler)

	// App-facing POE pattern report (public — the device reports a CONFIRMED fraud
	// campaign as ANONYMISED metadata). Persists into frauds_described. Backs the
	// app's CentralReportingClient.
	reportPatternHandler := &handlers.ReportPatternHandler{Client: client}
	mux.Handle("/api/v1/report_pattern", reportPatternHandler)

	// App-facing NAE quizzes (public — the Learn Center fetches awareness quizzes).
	// Returns active nae_questions in the app's Mcq shape (0-based correct index).
	naePublicHandler := &handlers.NaePublicHandler{Client: client}
	mux.Handle("/api/v1/nae/quizzes", naePublicHandler)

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

	// Suspicious Emails CRUD Handlers (protected)
	suspiciousEmailHandler := &handlers.SuspiciousEmailHandler{Client: client}
	mux.Handle("/api/suspicious-emails", middleware.AuthAndDeviceMiddleware(client, jwtSecret, suspiciousEmailHandler))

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

	// Admin read-only dashboard API (guarded by ADMIN_API_KEY).
	// GET /api/admin/dashboard      -> every table + headline counts in one payload
	// GET /api/admin/table?name=... -> a single table
	adminHandler := &handlers.AdminHandler{Client: client}
	mux.Handle("/api/admin/dashboard", middleware.AdminKeyMiddleware(adminKey, adminHandler))
	mux.Handle("/api/admin/table", middleware.AdminKeyMiddleware(adminKey, adminHandler))

	// Serve the built dashboard SPA (centralserver/frontend/dist) if present.
	// Falls back to index.html for client-side routes.
	frontendDir := os.Getenv("FRONTEND_DIST")
	if frontendDir == "" {
		frontendDir = "../frontend/dist"
	}
	if _, err := os.Stat(frontendDir); err == nil {
		mux.Handle("/", spaFileServer(frontendDir))
		log.Printf("Serving dashboard from %s", frontendDir)
	}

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
