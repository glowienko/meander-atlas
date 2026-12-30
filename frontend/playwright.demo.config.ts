import { defineConfig } from "@playwright/test";
import { normalizeBasePath } from "./scripts/basePath.ts";

const demoPort = Number(process.env.DEMO_PREVIEW_PORT ?? 4174);
const basePath = normalizeBasePath(process.env.VITE_BASE_PATH);

export default defineConfig({
  testDir: "./e2e",
  testMatch: "demo-showcase.spec.ts",
  timeout: 60_000,
  fullyParallel: false,
  retries: 0,
  reporter: [["list"]],
  use: {
    baseURL: `http://127.0.0.1:${demoPort}`,
    viewport: { width: 1280, height: 800 },
    headless: true,
    launchOptions: {
      args: [
        "--use-gl=angle",
        "--use-angle=swiftshader",
        "--enable-webgl",
        "--ignore-gpu-blocklist",
      ],
    },
  },
  webServer: {
    command: `VITE_DEMO_MODE=true VITE_BASE_PATH=${basePath} pnpm exec vite preview --outDir dist-demo --host 127.0.0.1 --port ${demoPort} --strictPort`,
    url: `http://127.0.0.1:${demoPort}${basePath}`,
    reuseExistingServer: false,
    timeout: 30_000,
  },
});
