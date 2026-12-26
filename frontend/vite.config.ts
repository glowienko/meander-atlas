import { rmSync } from "node:fs";
import { resolve } from "node:path";
import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { loadEnv, type Plugin } from "vite";
import { defineConfig } from "vitest/config";

function normalizeBasePath(raw?: string): string {
  const trimmed = raw?.trim() ?? "";
  if (trimmed.length === 0 || trimmed === "/") {
    return "/";
  }
  const inner = trimmed.replace(/^\/+|\/+$/g, "");
  return inner.length === 0 ? "/" : `/${inner}/`;
}

function excludeDemoAssetsPlugin(): Plugin {
  let outDir = "";
  return {
    name: "exclude-demo-assets",
    apply: "build",
    configResolved(config) {
      outDir = resolve(config.root, config.build.outDir);
    },
    closeBundle() {
      if (outDir.length > 0) {
        rmSync(resolve(outDir, "demo"), { recursive: true, force: true });
      }
    },
  };
}

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), "");
  const basePath = normalizeBasePath(env.VITE_BASE_PATH ?? process.env.VITE_BASE_PATH);
  const isDemoBuild = (env.VITE_DEMO_MODE ?? process.env.VITE_DEMO_MODE) === "true";
  const apiProxy = {
    "/api": {
      target:
        env.VITE_API_PROXY_TARGET ?? process.env.VITE_API_PROXY_TARGET ?? "http://localhost:8080",
      changeOrigin: true,
    },
  };

  return {
    base: basePath,
    plugins: [react(), tailwindcss(), ...(isDemoBuild ? [] : [excludeDemoAssetsPlugin()])],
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
  };
});
