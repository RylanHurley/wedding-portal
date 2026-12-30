import react from "@vitejs/plugin-react";
import { defineConfig } from "vitest/config";

// `npm run dev` shows changes at once. It gets its data from the local copy: `python -m localdev` in ../server.
const server = "http://localhost:8080";

export default defineConfig({
  plugins: [react()],
  build: { assetsInlineLimit: 0, modulePreload: { polyfill: false } },
  server: {
    proxy: Object.fromEntries(["/api", "/dev-login", "/home", "/photo", "/privacy", "^/.*/files/"].map((path) => [path, server])),
  },
  test: { environment: "jsdom", include: ["src/**/*.test.tsx"], restoreMocks: true },
});
