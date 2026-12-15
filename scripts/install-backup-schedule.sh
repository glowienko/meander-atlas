#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

source "$REPO_ROOT/scripts/lib/env.sh"
load_dotenv "$REPO_ROOT/.env"

LABEL="com.meanderatlas.db-backup"
PLIST_DIR="${HOME}/Library/LaunchAgents"
PLIST_PATH="${PLIST_DIR}/${LABEL}.plist"
BACKUPS_DIR="${APP_BACKUPS_DIR:-${HOME}/meander-atlas-data/backups}"
LOG_PATH="${BACKUPS_DIR}/launchd-backup.log"
HOUR="${BACKUP_SCHEDULE_HOUR:-22}"
MINUTE="${BACKUP_SCHEDULE_MINUTE:-0}"
DOMAIN="gui/$(id -u)"

MODE="install"
while [[ $# -gt 0 ]]; do
  case "$1" in
    --uninstall)
      MODE="uninstall"
      shift
      ;;
    --status)
      MODE="status"
      shift
      ;;
    -h|--help)
      printf 'Usage: %s [--status | --uninstall]\n' "$0"
      exit 0
      ;;
    *)
      printf 'FAIL: unknown argument: %s\n' "$1" >&2
      exit 1
      ;;
  esac
done

if [[ "$(uname -s)" != "Darwin" ]]; then
  printf 'FAIL: launchd backup scheduling is supported on macOS only (on Linux, use cron or a systemd timer calling ./scripts/backup-db.sh --skip-if-stopped)\n' >&2
  exit 1
fi

if [[ "$MODE" == "status" ]]; then
  if [[ -f "$PLIST_PATH" ]]; then
    printf 'Plist: %s\n' "$PLIST_PATH"
  else
    printf 'Plist: not installed (%s)\n' "$PLIST_PATH"
  fi
  if launchctl print "${DOMAIN}/${LABEL}" >/dev/null 2>&1; then
    printf 'LaunchAgent: loaded (%s/%s)\n' "$DOMAIN" "$LABEL"
  else
    printf 'LaunchAgent: not loaded\n'
  fi
  exit 0
fi

if [[ "$MODE" == "uninstall" ]]; then
  launchctl bootout "${DOMAIN}/${LABEL}" >/dev/null 2>&1 || true
  rm -f "$PLIST_PATH"
  printf '[backup-schedule] uninstalled %s\n' "$LABEL"
  exit 0
fi

mkdir -p "$PLIST_DIR" "$BACKUPS_DIR"

cat > "$PLIST_PATH" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key>
  <string>${LABEL}</string>
  <key>ProgramArguments</key>
  <array>
    <string>/bin/bash</string>
    <string>${REPO_ROOT}/scripts/backup-db.sh</string>
    <string>--skip-if-stopped</string>
  </array>
  <key>WorkingDirectory</key>
  <string>${REPO_ROOT}</string>
  <key>EnvironmentVariables</key>
  <dict>
    <key>PATH</key>
    <string>/Applications/Docker.app/Contents/Resources/bin:/opt/homebrew/bin:/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin</string>
  </dict>
  <key>StartCalendarInterval</key>
  <dict>
    <key>Hour</key>
    <integer>${HOUR}</integer>
    <key>Minute</key>
    <integer>${MINUTE}</integer>
  </dict>
  <key>StandardOutPath</key>
  <string>${LOG_PATH}</string>
  <key>StandardErrorPath</key>
  <string>${LOG_PATH}</string>
  <key>RunAtLoad</key>
  <false/>
</dict>
</plist>
EOF

launchctl bootout "${DOMAIN}/${LABEL}" >/dev/null 2>&1 || true
launchctl bootstrap "$DOMAIN" "$PLIST_PATH"
printf '[backup-schedule] PASS: installed daily backup at %02d:%02d (%s)\n' "$HOUR" "$MINUTE" "$PLIST_PATH"
printf '[backup-schedule] log file: %s\n' "$LOG_PATH"
