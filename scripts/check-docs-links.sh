#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

python3 - << 'PY'
import json
import pathlib
import re
import sys

root = pathlib.Path.cwd()
doc_files = ["AGENTS.md", "CONTEXT.md", "docs/guardrails-index.md"]
skills_dir = root / ".agents" / "skills"
if skills_dir.is_dir():
    doc_files.extend(
        sorted(path.relative_to(root).as_posix() for path in skills_dir.glob("*/SKILL.md"))
    )
pkg_path = root / "frontend" / "package.json"
scripts = {}
if pkg_path.is_file():
    scripts = json.loads(pkg_path.read_text(encoding="utf-8")).get("scripts", {})

repo_path_prefix = re.compile(
    r"^(?:\./)?("
    r"backend/|frontend/|scripts/|contracts/|docs/|\.agents/"
    r"|\.gitleaks\.toml$|\.gitignore$|\.env\.example$|compose\.yml$|AGENTS\.md$|CONTEXT\.md$"
    r")"
)
template_marker = re.compile(r"[*<>{}]|\.\.\.|NNNN")
pnpm_run_re = re.compile(r"pnpm\s+--dir\s+frontend\s+run\s+([A-Za-z0-9:_-]+)")

violations = []

for rel_doc in doc_files:
    doc_path = root / rel_doc
    if not doc_path.is_file():
        continue
    text = doc_path.read_text(encoding="utf-8")
    for span in re.findall(r"`([^`]+)`", text):
        first_token = span.strip().split()[0] if span.strip() else ""
        candidate = first_token.lstrip("./") if first_token.startswith("./") else first_token
        if repo_path_prefix.match(first_token) and not template_marker.search(candidate):
            if not (root / candidate).exists():
                violations.append(f"{rel_doc}: missing referenced path `{candidate}`")
        for match in pnpm_run_re.finditer(span):
            script_name = match.group(1)
            if script_name not in scripts:
                violations.append(
                    f"{rel_doc}: missing frontend/package.json script `{script_name}`"
                )

if violations:
    sys.stderr.write("Doc link/script violations detected:\n")
    for violation in violations:
        sys.stderr.write(f"  - {violation}\n")
    sys.exit(1)
PY
