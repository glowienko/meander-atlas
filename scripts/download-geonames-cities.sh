#!/usr/bin/env bash
set -euo pipefail

FORCE=false
for arg in "$@"; do
  case "$arg" in
    --force) FORCE=true ;;
    *)
      printf 'Usage: %s [--force]\n' "$0" >&2
      exit 2
      ;;
  esac
done

BOUNDARIES_DIR="${APP_BOUNDARIES_DIR:-${HOME}/meander-atlas-data/boundaries}"
mkdir -p "$BOUNDARIES_DIR"

BASE_URL="https://download.geonames.org/export/dump"
ZIP_FILE="cities15000.zip"
RAW_FILE="cities15000.txt"
TARGET_FILE="geonames-cities15000.tsv"
MIN_RAW_BYTES=$((1024 * 1024))
MIN_CITY_ROWS=20000

CURRENT_TMP_FILE=""
CURRENT_TMP_DIR=""
cleanup() {
  if [[ -n "${CURRENT_TMP_FILE:-}" ]]; then
    rm -f "$CURRENT_TMP_FILE"
  fi
  if [[ -n "${CURRENT_TMP_DIR:-}" ]]; then
    rm -rf "$CURRENT_TMP_DIR"
  fi
}
trap cleanup EXIT INT TERM

TARGET_PATH="${BOUNDARIES_DIR}/${TARGET_FILE}"

if [[ "$FORCE" != true && -s "$TARGET_PATH" ]]; then
  EXISTING_ROWS=$(( $(wc -l < "$TARGET_PATH" | tr -d '[:space:]') - 1 ))
  if [[ "$EXISTING_ROWS" -ge "$MIN_CITY_ROWS" ]]; then
    printf 'Exists (%s cities): %s\n' "$EXISTING_ROWS" "$TARGET_PATH"
    exit 0
  fi
  printf 'Existing %s looks truncated (%s rows); re-downloading\n' "$TARGET_PATH" "$EXISTING_ROWS" >&2
fi

CURRENT_TMP_DIR="$(mktemp -d)"
CURRENT_TMP_FILE="$(mktemp "${BOUNDARIES_DIR}/.${TARGET_FILE}.XXXXXX")"

printf 'Downloading %s/%s\n' "$BASE_URL" "$ZIP_FILE"
curl -fsSL --retry 3 --retry-delay 2 "${BASE_URL}/${ZIP_FILE}" -o "${CURRENT_TMP_DIR}/${ZIP_FILE}"
if [[ ! -s "${CURRENT_TMP_DIR}/${ZIP_FILE}" ]]; then
  printf 'FAIL: downloaded empty file from %s/%s\n' "$BASE_URL" "$ZIP_FILE" >&2
  exit 1
fi

unzip -oq "${CURRENT_TMP_DIR}/${ZIP_FILE}" -d "$CURRENT_TMP_DIR"
RAW_PATH="${CURRENT_TMP_DIR}/${RAW_FILE}"
if [[ ! -s "$RAW_PATH" ]]; then
  printf 'FAIL: %s missing after unzip\n' "$RAW_PATH" >&2
  exit 1
fi

RAW_BYTES="$(wc -c < "$RAW_PATH" | tr -d '[:space:]')"
if [[ "$RAW_BYTES" -lt "$MIN_RAW_BYTES" ]]; then
  printf 'FAIL: %s looks truncated (%s bytes < %s)\n' "$RAW_FILE" "$RAW_BYTES" "$MIN_RAW_BYTES" >&2
  exit 1
fi

awk -F'\t' -v OFS='\t' '
  BEGIN {
    print "geoname_id", "name", "asciiname", "country_code", "admin1_code", "lat", "lng", "population"
  }
  NF >= 15 {
    print $1, $2, $3, $9, $11, $5, $6, $15
  }
' "$RAW_PATH" > "$CURRENT_TMP_FILE"

TSV_ROWS=$(( $(wc -l < "$CURRENT_TMP_FILE" | tr -d '[:space:]') - 1 ))
if [[ "$TSV_ROWS" -lt "$MIN_CITY_ROWS" ]]; then
  printf 'FAIL: parsed %s cities (expected >= %s)\n' "$TSV_ROWS" "$MIN_CITY_ROWS" >&2
  exit 1
fi

chmod 0644 "$CURRENT_TMP_FILE"
mv -f "$CURRENT_TMP_FILE" "$TARGET_PATH"
CURRENT_TMP_FILE=""

printf 'Saved (%s cities): %s\n' "$TSV_ROWS" "$TARGET_PATH"
