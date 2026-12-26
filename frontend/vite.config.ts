import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { defineConfig } from "vitest/config";

function normalizeBasePath(raw?: string): string {
  const trimmed = raw?.trim() ?? "";
  if (trimmed.length === 0 || trimmed === "/") {
    return "/";
  }
  const inner = trimmed.replace(/^\/+|\/+$/g, "");
  return inner.length === 0 ? "/" : `/${inner}/`;
}

const basePath = normalizeBasePath(process.env.VITE_BASE_PATH);
const isDemoBuild = process.env.VITE_DEMO_MODE === "true";
const apiProxy = {
  "/api": {
    target: process.env.VITE_API_PROXY_TARGET ?? "http://localhost:8080",
    changeOrigin: true,
  },
};

export default defineConfig({
  base: basePath,
  plugins: [react(), tailwindcss()],
  build: {
    assetsInlineLimit: (filePath) => (filePath.includes("flag-icons") ? false : undefined),
  },
  server: {
    port: 5173,
    proxy: apiProxy,
  },
  preview: {
    port: 4173,
    ...(isDemoBuild ? {} : { proxy: apiProxy }),
  },
  test: {
    environment: "jsdom",
    globals: true,
    setupFiles: "./src/test/setup.ts",
    include: ["src/**/*.test.{ts,tsx}"],
  },
});
