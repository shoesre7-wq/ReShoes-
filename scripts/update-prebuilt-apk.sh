#!/usr/bin/env bash
set -euo pipefail

# Atomically syncs the latest built debug APK into apk-distribution/app-debug.apk,
# regenerates apk-distribution/app-debug.apk.sha256 (UTF-8 without BOM, LF),
# and verifies ZIP integrity, optional aapt2 metadata, and SHA-256 checksum parity.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

EXPECTED_APP_ID="com.aistudio.reshoestech.krmvqz"
APK_DIR="${REPO_ROOT}/apk-distribution"
APK_FILENAME="app-debug.apk"
SHA_FILENAME="app-debug.apk.sha256"
DEST_APK="${APK_DIR}/${APK_FILENAME}"
DEST_SHA="${APK_DIR}/${SHA_FILENAME}"

if [[ $# -ge 1 ]]; then
  SOURCE_APK="$1"
elif [[ -f "${REPO_ROOT}/app/build/outputs/apk/debug/app-debug.apk" ]]; then
  SOURCE_APK="${REPO_ROOT}/app/build/outputs/apk/debug/app-debug.apk"
elif [[ -f "${REPO_ROOT}/.build-outputs/app-debug.apk" ]]; then
  SOURCE_APK="${REPO_ROOT}/.build-outputs/app-debug.apk"
else
  echo "ERROR: Source APK not found. Build first (e.g. 'gradle :app:assembleDebug') or pass the APK path as an argument." >&2
  exit 1
fi

if [[ ! -f "$SOURCE_APK" || ! -s "$SOURCE_APK" ]]; then
  echo "ERROR: Source APK does not exist or is empty: ${SOURCE_APK}" >&2
  exit 1
fi

calc_sha256() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$1" | awk '{print tolower($1)}'
  elif command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$1" | awk '{print tolower($1)}'
  else
    echo "ERROR: Neither sha256sum nor shasum is available." >&2
    exit 1
  fi
}

verify_sha256_file() {
  local dir="$1"
  local sha_file="$2"
  if command -v sha256sum >/dev/null 2>&1; then
    (cd "$dir" && sha256sum -c "$sha_file")
  else
    (cd "$dir" && shasum -a 256 -c "$sha_file")
  fi
}

echo "[1/4] Verifying source APK archive integrity: ${SOURCE_APK}"
unzip -tq "$SOURCE_APK"

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
AAPT2_BIN=""
if [[ -n "$SDK_ROOT" && -d "${SDK_ROOT}/build-tools" ]]; then
  AAPT2_BIN="$(find "${SDK_ROOT}/build-tools" -maxdepth 2 -type f -name "aapt2" 2>/dev/null | sort -V | tail -n 1 || true)"
fi
if [[ -n "$AAPT2_BIN" && -x "$AAPT2_BIN" ]]; then
  ACTUAL_APP_ID="$("$AAPT2_BIN" dump badging "$SOURCE_APK" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -n 1)"
  if [[ "$ACTUAL_APP_ID" != "$EXPECTED_APP_ID" ]]; then
    echo "ERROR: Application ID mismatch: expected '${EXPECTED_APP_ID}', got '${ACTUAL_APP_ID}'." >&2
    exit 1
  fi
  echo "      Verified Application ID: ${ACTUAL_APP_ID}"
fi

mkdir -p "$APK_DIR"
TMP_APK="${APK_DIR}/.${APK_FILENAME}.tmp.$$"
TMP_SHA="${APK_DIR}/.${SHA_FILENAME}.tmp.$$"
trap 'rm -f "$TMP_APK" "$TMP_SHA"' EXIT

echo "[2/4] Copying APK and generating GNU SHA-256 checksum (UTF-8 no BOM, LF)..."
cp -f "$SOURCE_APK" "$TMP_APK"
SHA256_HASH="$(calc_sha256 "$TMP_APK")"
printf '%s  %s\n' "$SHA256_HASH" "$APK_FILENAME" > "$TMP_SHA"

echo "[3/4] Atomically promoting staged APK and checksum into ${APK_DIR}..."
mv -f "$TMP_APK" "$DEST_APK"
mv -f "$TMP_SHA" "$DEST_SHA"

echo "[4/4] Running final verification (ZIP archive + SHA-256 parity)..."
unzip -tq "$DEST_APK"
verify_sha256_file "$APK_DIR" "$SHA_FILENAME"

APK_BYTES="$(wc -c < "$DEST_APK" | tr -d '[:space:]')"
echo "SUCCESS: Synced ${DEST_APK} (${APK_BYTES} bytes)"
echo "Checksum: $(cat "$DEST_SHA")"
