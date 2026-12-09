#!/usr/bin/env bash
set -euo pipefail

REPO="Udean777/Sendrift"
APP_NAME="Sendrift.app"
INSTALL_DIR="${SENDRIFT_INSTALL_DIR:-/Applications}"
VERSION="${SENDRIFT_VERSION:-}"
LOCAL_DMG="${SENDRIFT_LOCAL_DMG:-}"

if [[ "$(uname -s)" != "Darwin" ]]; then
  echo "Error: This installer is only for macOS." >&2
  exit 1
fi

if [[ "$(uname -m)" != "arm64" ]]; then
  echo "Error: Sendrift macOS builds currently target Apple Silicon (arm64)." >&2
  exit 1
fi

TMP_DIR="$(cd "$(mktemp -d)" && pwd -P)"
MOUNT_POINT=""

cleanup() {
  if [[ -n "$MOUNT_POINT" ]] && [[ -d "$MOUNT_POINT" ]]; then
    hdiutil detach "$MOUNT_POINT" -quiet 2>/dev/null || hdiutil detach "$MOUNT_POINT" -force -quiet 2>/dev/null || true
  fi
  rm -rf "$TMP_DIR"
}
trap cleanup EXIT

if [[ -n "$LOCAL_DMG" ]]; then
  if [[ ! -f "$LOCAL_DMG" ]]; then
    echo "Error: Local DMG not found: $LOCAL_DMG" >&2
    exit 1
  fi
  DMG_PATH="$LOCAL_DMG"
  echo "Using local DMG: $DMG_PATH"
else
  if [[ -z "$VERSION" ]]; then
    echo "Fetching latest Sendrift release metadata..."
    LATEST_JSON="$(curl -fsSL "https://api.github.com/repos/${REPO}/releases/latest")"
    VERSION="$(printf '%s' "$LATEST_JSON" | ruby -rjson -e 'puts JSON.parse(STDIN.read).fetch("tag_name").sub(/^v/, "")')"
  else
    VERSION="${VERSION#v}"
  fi

  DMG_FILE="Sendrift-v${VERSION}-macOS-arm64.dmg"
  BASE_URL="https://github.com/${REPO}/releases/download/v${VERSION}"
  DMG_PATH="${TMP_DIR}/${DMG_FILE}"
  CHECKSUM_PATH="${TMP_DIR}/SHA256SUMS.txt"

  echo "Downloading ${DMG_FILE}..."
  curl -fL --progress-bar "${BASE_URL}/${DMG_FILE}" -o "$DMG_PATH"
  curl -fsSL "${BASE_URL}/SHA256SUMS.txt" -o "$CHECKSUM_PATH"

  echo "Verifying SHA-256 checksum..."
  EXPECTED_SHA="$(awk -v file="$DMG_FILE" '$2 == file { print $1; exit }' "$CHECKSUM_PATH")"
  if [[ -z "$EXPECTED_SHA" ]]; then
    echo "Error: Checksum entry for ${DMG_FILE} not found in SHA256SUMS.txt." >&2
    exit 1
  fi
  ACTUAL_SHA="$(shasum -a 256 "$DMG_PATH" | awk '{ print $1 }')"
  if [[ "$EXPECTED_SHA" != "$ACTUAL_SHA" ]]; then
    echo "Error: SHA-256 mismatch for ${DMG_FILE}." >&2
    exit 1
  fi
fi

MOUNT_POINT="${TMP_DIR}/mnt"
mkdir -p "$MOUNT_POINT"
hdiutil attach "$DMG_PATH" -nobrowse -readonly -mountpoint "$MOUNT_POINT" -quiet

SOURCE_APP="${MOUNT_POINT}/${APP_NAME}"
if [[ ! -d "$SOURCE_APP" ]]; then
  echo "Error: ${APP_NAME} not found inside DMG." >&2
  exit 1
fi

mkdir -p "$INSTALL_DIR" 2>/dev/null || true
TARGET_APP="${INSTALL_DIR}/${APP_NAME}"

echo "Installing ${APP_NAME} to ${INSTALL_DIR}..."
if [[ -w "$INSTALL_DIR" ]]; then
  rm -rf "$TARGET_APP"
  ditto "$SOURCE_APP" "$TARGET_APP"
  xattr -cr "$TARGET_APP"
else
  sudo rm -rf "$TARGET_APP"
  sudo ditto "$SOURCE_APP" "$TARGET_APP"
  sudo xattr -cr "$TARGET_APP"
fi

hdiutil detach "$MOUNT_POINT" -quiet 2>/dev/null || hdiutil detach "$MOUNT_POINT" -force -quiet 2>/dev/null || true
MOUNT_POINT=""

echo "Done! Sendrift has been installed to ${TARGET_APP}."
echo "Launch with: open -a \"${TARGET_APP}\""
