import fs from "node:fs";
import path from "node:path";

const distDir = path.resolve(process.cwd(), "dist");
const forbiddenDir = path.join(distDir, "demo");
const forbiddenMarkers = ["demo-memory", "regions-demo.geojson", "warm travertine light"];
const SCANNED_EXTENSIONS = new Set([".js", ".mjs", ".css", ".html", ".json"]);

function fail(message) {
  process.stderr.write(`FAIL: ${message}\n`);
  process.exit(1);
}

function collectFiles(dir) {
  const files = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const fullPath = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      files.push(...collectFiles(fullPath));
    } else if (entry.isFile() && SCANNED_EXTENSIONS.has(path.extname(entry.name))) {
      files.push(fullPath);
    }
  }
  return files;
}

if (!fs.existsSync(path.join(distDir, "index.html"))) {
  fail(`normal build output is missing at ${distDir}; run vite build first`);
}

if (fs.existsSync(forbiddenDir)) {
  fail(`normal build must not contain demo assets: ${forbiddenDir}`);
}

for (const file of collectFiles(distDir)) {
  const content = fs.readFileSync(file, "utf8");
  for (const marker of forbiddenMarkers) {
    if (content.includes(marker)) {
      fail(`normal build leaked demo marker "${marker}" into ${path.relative(distDir, file)}`);
    }
  }
}
