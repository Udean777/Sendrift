#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$REPO_ROOT"

echo "[1/4] Checking Kotlin formatting (ktlintCheck)..."
./gradlew ktlintCheck --no-daemon

echo "[2/4] Running shared commonTest suite (Android host)..."
./gradlew :shared:testAndroidHostTest --no-daemon

echo "[3/4] Running Android Lint (warningsAsErrors) and building Debug + Release APKs..."
./gradlew :androidApp:lintDebug :androidApp:assembleDebug :androidApp:assembleRelease --no-daemon

if [[ "$(uname -s)" == "Darwin" ]]; then
  echo "[4/4] Running iOS Simulator tests and SwiftUI Xcode build..."
  if [[ -d "/Applications/Xcode.app/Contents/Developer" ]]; then
    export DEVELOPER_DIR="/Applications/Xcode.app/Contents/Developer"
  fi
  ./gradlew :shared:iosSimulatorArm64Test --no-daemon
  xcodebuild \
    -project iosApp/iosApp.xcodeproj \
    -scheme iosApp \
    -destination 'generic/platform=iOS Simulator' \
    -configuration Debug \
    CODE_SIGNING_ALLOWED=NO \
    build
else
  echo "[4/4] Skipping macOS-only iOS checks on $(uname -s)."
fi

echo "ALL CHECKS PASSED: Zero errors and warnings. Safe to push and open PR."
