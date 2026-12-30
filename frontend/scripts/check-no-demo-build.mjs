import fs from "node:fs";
import path from "node:path";

const args = process.argv.slice(2);
const isDemoBuild = args.includes("--demo");
const distArg = args.find((arg) => arg.startsWith("--dist="));
const distDir = path.resolve(process.cwd(), distArg ? distArg.slice("--dist=".length) : "dist");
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
    } else if (entry.isFile()) {
      files.push(fullPath);
    }
  }
  return files;
}

if (!fs.existsSync(path.join(distDir, "index.html"))) {
  fail(`build output is missing at ${distDir}; run vite build first`);
}

const allFiles = collectFiles(distDir);

for (const file of allFiles) {
  if (path.extname(file) === ".mjs") {
    fail(
      `build must emit script assets as .js, found ${path.relative(distDir, file)}: servers without an .mjs MIME type serve it as application/octet-stream and the module worker fails to load`,
    );
  }
}

if (!isDemoBuild) {
  if (fs.existsSync(forbiddenDir)) {
    fail(`normal build must not contain demo assets: ${forbiddenDir}`);
  }
  for (const file of allFiles) {
    if (!SCANNED_EXTENSIONS.has(path.extname(file))) {
      continue;
    }
    const content = fs.readFileSync(file, "utf8");
    for (const marker of forbiddenMarkers) {
      if (content.includes(marker)) {
        fail(`normal build leaked demo marker "${marker}" into ${path.relative(distDir, file)}`);
      }
    }
  }
}
