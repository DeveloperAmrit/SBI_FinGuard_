import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

// During development, `npm run dev` proxies /api to the Go backend on :8080 so
// the dashboard and API share an origin (no CORS headaches). In production the
// backend serves the built `dist/` folder directly, so relative /api calls work.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      "/api": {
        target: process.env.VITE_API_TARGET || "http://localhost:8080",
        changeOrigin: true,
      },
    },
  },
  build: {
    outDir: "dist",
  },
});
