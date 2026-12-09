#!/usr/bin/env bash
set -euo pipefail

REPO="Udean777/Sendrift"
VERSION="${SENDRIFT_VERSION:-}"
LOCAL_DEB="${SENDRIFT_LOCAL_DEB:-}"
DRY_RUN="${SENDRIFT_DRY_RUN:-0}"

if [[ "$(uname -s)" != "Linux" ]]; then
  echo "Error: This installer is only for Linux." >&2
  exit 1
fi

if [[ "$(uname -m)" != "x86_64" ]]; then
  echo "Error: Sendrift Linux packages currently target x86_64 (amd64)." >&2
  exit 1
fi

for cmd in curl sha256sum apt-get; do
  if ! command -v "$cmd" >/dev/null 2>&1; then
    echo "Error: Required command '$cmd' not found. This installer targets Debian/Ubuntu-based x64 distributions." >&2
    exit 1
  fi
done

TMP_DIR="$(mktemp -d)"
cleanup() {
  rm -rf "$TMP_DIR"
}
trap cleanup EXIT

if [[ -n "$LOCAL_DEB" ]]; then
  if [[ ! -f "$LOCAL_DEB" ]]; then
    echo "Error: Local DEB not found: $LOCAL_DEB" >&2
    exit 1
  fi
  DEB_PATH="$LOCAL_DEB"
  echo "Using local DEB: $DEB_PATH"
else
  if [[ -z "$VERSION" ]]; then
    echo "Fetching latest Sendrift release metadata..."
    LATEST_JSON="$(curl -fsSL "https://api.github.com/repos/${REPO}/releases/latest")"
    if command -v python3 >/dev/null 2>&1; then
      VERSION="$(printf '%s' "$LATEST_JSON" | python3 -c 'import json, sys; print(json.load(sys.stdin)["tag_name"].lstrip("v"))')"
    else
      VERSION="$(printf '%s\n' "$LATEST_JSON" | grep -m1 '"tag_name"' | sed -E 's/.*"v?([^"]+)".*/\1/')"
    fi
    if [[ -z "$VERSION" ]]; then
      echo "Error: Could not determine latest Sendrift release version." >&2
      exit 1
    fi
  else
    VERSION="${VERSION#v}"
  fi

  DEB_FILE="Sendrift-v${VERSION}-Linux-x64.deb"
  BASE_URL="https://github.com/${REPO}/releases/download/v${VERSION}"
  DEB_PATH="${TMP_DIR}/${DEB_FILE}"
  CHECKSUM_PATH="${TMP_DIR}/SHA256SUMS.txt"

  echo "Downloading ${DEB_FILE}..."
  curl -fL --progress-bar "${BASE_URL}/${DEB_FILE}" -o "$DEB_PATH"
  curl -fsSL "${BASE_URL}/SHA256SUMS.txt" -o "$CHECKSUM_PATH"

  echo "Verifying SHA-256 checksum..."
  EXPECTED_SHA="$(awk -v file="$DEB_FILE" '$2 == file { print $1; exit }' "$CHECKSUM_PATH")"
  if [[ -z "$EXPECTED_SHA" ]]; then
    echo "Error: Checksum entry for ${DEB_FILE} not found in SHA256SUMS.txt." >&2
    exit 1
  fi
  ACTUAL_SHA="$(sha256sum "$DEB_PATH" | awk '{ print $1 }')"
  if [[ "$EXPECTED_SHA" != "$ACTUAL_SHA" ]]; then
    echo "Error: SHA-256 mismatch for ${DEB_FILE}." >&2
    exit 1
  fi
fi

if [[ "$DRY_RUN" == "1" ]]; then
  echo "Dry run enabled; skipping apt-get install for ${DEB_PATH}."
  exit 0
fi

echo "Installing ${DEB_PATH} via apt-get..."
if [[ "${EUID:-$(id -u)}" -eq 0 ]]; then
  DEBIAN_FRONTEND=noninteractive apt-get install -y "$DEB_PATH"
else
  sudo DEBIAN_FRONTEND=noninteractive apt-get install -y "$DEB_PATH"
fi

echo "Done! Sendrift has been installed. Launch it from your application menu or run: /opt/sendrift/bin/sendrift"
