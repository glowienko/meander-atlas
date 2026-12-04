import { spawn } from "node:child_process";

const tasks = process.argv.slice(2);
if (tasks.length === 0) {
  process.stderr.write("Usage: node scripts/run-parallel.mjs <script>...\n");
  process.exit(2);
}

const pnpmBin = process.platform === "win32" ? "pnpm.cmd" : "pnpm";
const activeChildren = new Set();

function forwardSignal(signal) {
  for (const child of activeChildren) {
    child.kill(signal);
  }
  process.exit(signal === "SIGINT" ? 130 : 143);
}

process.on("SIGINT", () => forwardSignal("SIGINT"));
process.on("SIGTERM", () => forwardSignal("SIGTERM"));

function runScript(scriptName) {
  return new Promise((resolve) => {
    const child = spawn(pnpmBin, ["run", scriptName], {
      cwd: process.cwd(),
      env: process.env,
      stdio: ["ignore", "pipe", "pipe"],
    });
    activeChildren.add(child);
    const chunks = [];
    child.stdout.on("data", (chunk) => chunks.push(chunk));
    child.stderr.on("data", (chunk) => chunks.push(chunk));
    child.on("error", (err) => {
      activeChildren.delete(child);
      resolve({ scriptName, code: 1, output: err.message });
    });
    child.on("close", (code) => {
      activeChildren.delete(child);
      resolve({
        scriptName,
        code: code ?? 1,
        output: Buffer.concat(chunks).toString("utf8"),
      });
    });
  });
}

const results = await Promise.all(tasks.map(runScript));
const failed = results.filter((result) => result.code !== 0);

if (failed.length > 0) {
  for (const failure of failed) {
    process.stderr.write(`\nFAIL: pnpm run ${failure.scriptName} (exit ${failure.code})\n`);
    process.stderr.write(failure.output);
    if (!failure.output.endsWith("\n")) {
      process.stderr.write("\n");
    }
  }
  process.exit(1);
}
