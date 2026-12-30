import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import test from "node:test";
import { collectViolations, resolveCliFiles, scanSource } from "./check-no-comments.mjs";

test("allows URLs, template expressions, regex literals, and JSX apostrophes/slashes", () => {
  const source = [
    'const url = "https://tiles.openfreemap.org/styles/positron";',
    `const path = \`\${url}//tiles/\${1 + 2}'s\`;`,
    "const regex = /\\/\\//;",
    "export function Sample() {",
    "  return <p>It's open 24/7 // http://example.com /* literal */</p>;",
    "}",
  ].join("\n");

  assert.deepEqual(scanSource(source, "sample.tsx"), []);
});

test("allows explicit tool directives only", () => {
  const source = [
    "// biome-ignore lint/suspicious/noConsole: debug",
    "const a = 1;",
    "// @ts-expect-error intentional check",
    "const b: string = 1;",
    'const mod = import(/* @vite-ignore */ "x");',
    "export { a, b, mod };",
  ].join("\n");

  assert.deepEqual(scanSource(source, "directives.ts"), []);
});

test("rejects line, block, JSX, empty-block, and post-template comments", () => {
  assert.equal(scanSource("// comment only\n", "only.ts").length, 1);
  assert.equal(scanSource(`const x = \`\${a}'s\`;\n// real comment\n`, "after-tpl.ts").length, 1);
  assert.equal(scanSource("function f(/* param */) { /* empty */ }\n", "empty.ts").length, 2);
  assert.equal(
    scanSource("export const C = () => <div>{/* jsx comment */}</div>;\n", "jsx.tsx").length,
    1,
  );
  assert.equal(scanSource("export const x = 1; // trailing\n", "trailing.ts").length, 1);
});

function makeWorkspace(t) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "no-comments-"));
  t.after(() => fs.rmSync(root, { recursive: true, force: true }));
  const write = (relPath, content) => {
    const fullPath = path.join(root, relPath);
    fs.mkdirSync(path.dirname(fullPath), { recursive: true });
    fs.writeFileSync(fullPath, content, "utf8");
    return fullPath;
  };
  return { root, write };
}

test("single-file CLI argument reports only that file", (t) => {
  const { root, write } = makeWorkspace(t);
  write("frontend/src/clean.ts", "export const clean = 1;\n");
  write("frontend/src/commented.ts", "// nope\nexport const commented = 1;\n");

  const files = resolveCliFiles(["frontend/src/commented.ts"], root);
  assert.equal(files.length, 1);
  assert.equal(path.relative(root, files[0]), path.join("frontend", "src", "commented.ts"));
  assert.equal(collectViolations(["frontend/src/commented.ts"], root).length, 1);
  assert.equal(collectViolations(["frontend/src/clean.ts"], root).length, 0);
});

test("multi-file CLI arguments accept repo-root and frontend-relative paths", (t) => {
  const { root, write } = makeWorkspace(t);
  write("frontend/src/clean.ts", "export const clean = 1;\n");
  write("frontend/e2e/flow.ts", "export const flow = 1;\n");
  write("frontend/src/nested/commented.tsx", "// nope\nexport const C = () => <div />;\n");

  const fromRepoRoot = ["frontend/src/clean.ts", "frontend/e2e/flow.ts"];
  assert.equal(collectViolations(fromRepoRoot, root).length, 0);

  const mixed = ["src/clean.ts", "frontend/src/nested/commented.tsx"];
  const violations = collectViolations(mixed, root);
  assert.equal(violations.length, 1);
  assert.match(violations[0], /commented\.tsx:1: forbidden comment$/);
});

test("CLI arguments outside src/ e2e/ and schema.d.ts are ignored", (t) => {
  const { root, write } = makeWorkspace(t);
  write("frontend/src/api/schema.d.ts", "// generated\nexport type T = string;\n");
  write("frontend/scripts/tool.ts", "// not scanned\nexport const x = 1;\n");
  write("frontend/src/bundle.js", "// js not in cli scope\n");
  write("docs/notes.md", "// markdown\n");

  const args = [
    "frontend/src/api/schema.d.ts",
    "frontend/scripts/tool.ts",
    "frontend/src/bundle.js",
    "docs/notes.md",
  ];
  assert.deepEqual(resolveCliFiles(args, root), []);
  assert.deepEqual(collectViolations(args, root), []);
});

test("CLI arguments naming missing files are skipped", (t) => {
  const { root, write } = makeWorkspace(t);
  write("frontend/src/clean.ts", "export const clean = 1;\n");

  assert.deepEqual(resolveCliFiles(["frontend/src/missing.ts"], root), []);
  assert.deepEqual(
    collectViolations(["frontend/src/missing.ts", "frontend/src/clean.ts"], root),
    [],
  );
});
