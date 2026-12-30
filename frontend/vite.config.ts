import { rmSync } from "node:fs";
import { resolve } from "node:path";
import { fileURLToPath } from "node:url";
import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { loadEnv, type Plugin } from "vite";
import { defineConfig } from "vitest/config";
import { normalizeBasePath } from "./scripts/basePath.ts";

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

function scriptSafeAssetFileNames(asset: { names: readonly string[] }): string {
  const sourceName = asset.names[0] ?? "";
  return sourceName.endsWith(".mjs") ? "assets/[name]-[hash].js" : "assets/[name]-[hash][extname]";
}

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, fileURLToPath(new URL(".", import.meta.url)), "VITE_");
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
      rolldownOptions: {
        output: {
          assetFileNames: scriptSafeAssetFileNames,
        },
      },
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
