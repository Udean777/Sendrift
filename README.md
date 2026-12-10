# Sendrift KMP

![Sendrift — Peer-to-Peer File Transfer Without Cloud](docs/assets/sendrift-og-banner.jpg)

Sendrift is a cross-platform peer-to-peer file transfer and local transfer-history app for **Android**, **iOS**, **macOS**, **Windows**, **Linux**, and **Web**, built with Kotlin Multiplatform plus an Astro/WebRTC browser client.

> Looking for installation instructions for any platform? See [docs/INSTALL.md](docs/INSTALL.md).
> Looking for architecture diagrams, protocol sequences, module layout, or tech stack details? See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

---

## Features

- **Foreground Auto-Discovery & Continuous Advertising**
  - Automatically advertises and discovers nearby Sendrift devices on the local network (`_sendrift._tcp`) whenever the app is in the foreground.
  - Stays active across tab switches and ongoing transfers, pauses cleanly in the background, and includes manual **Pause / Resume** and **Refresh** controls.
- **Two-Way Transfer Confirmation**
  - **Sender:** Displays a confirmation prompt before sending an offer, followed by a waiting state with a 4-digit verification code and cancel support.
  - **Receiver:** Shows a global incoming transfer prompt across all tabs with sender details, file summary, 4-digit verification code, 45-second timeout, and automatic `BUSY` rejection when another transfer is active.
- **Chunked LAN Peer-to-Peer File Transfer**
  - Streams files directly over local TCP with live progress and transfer speed (Mbps).
  - Supports multi-file selection via native file pickers and saves received files to `Download/Sendrift` (Android) or `Documents/Sendrift` in the Files app (iOS).
- **Offline-First Transfer History & Sync**
  - Persists transfer records locally with instant search, status filtering, and optimistic deletes.
  - Queues offline changes and synchronizes deltas automatically when connected.

---

## Installation

See the complete multi-platform guide in **[docs/INSTALL.md](docs/INSTALL.md)** (covers Android APK, macOS, Windows, Linux, iOS local Xcode build, and SHA-256 verification).

- **macOS (Apple Silicon `arm64`, 1-line CLI):**
  ```bash
  curl -fsSL https://raw.githubusercontent.com/Udean777/Sendrift/main/scripts/install-macos.sh | bash
  ```
- **macOS (Homebrew Cask):**
  ```bash
  brew tap Udean777/sendrift https://github.com/Udean777/Sendrift.git
  brew install --cask Udean777/sendrift/sendrift-app
  ```
- **Linux (Debian / Ubuntu `x86_64`, 1-line CLI):**
  ```bash
  curl -fsSL https://raw.githubusercontent.com/Udean777/Sendrift/main/scripts/install-linux.sh | bash
  ```
- **Android / Windows / Manual downloads:** [GitHub Releases](https://github.com/Udean777/Sendrift/releases)

---

## Setup & Running Locally

### Prerequisites
- **JDK 17+**
- **Android SDK** (`compileSdk 37` / `minSdk 24`)
- **macOS with Xcode 16+** (required for iOS builds and tests)

### 1. Clone & Verify
```bash
git clone <repo-url>
cd sendrift-kmp
bash scripts/verify_before_push.sh
```

### 2. Android Setup
```bash
# Build Debug APK
./gradlew :androidApp:assembleDebug

# Build Release APK (unsigned unless keystore is configured)
./gradlew :androidApp:assembleRelease
```

For local signed Release builds, create `keystore.properties` in the project root (ignored by Git):
```properties
storeFile=keystores/sendrift-release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```
Or pass `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, `VERSION_CODE`, and `VERSION_NAME` as environment variables.

### 3. iOS Setup
1. For physical device signing, create `iosApp/Configuration/Local.xcconfig` (ignored by Git) or set `TEAM_ID` locally in `iosApp/Configuration/Config.xcconfig`.
2. Open `iosApp/iosApp.xcodeproj` in Xcode and run the `iosApp` scheme, or build for Simulator via CLI:
   ```bash
   xcodebuild \
     -project iosApp/iosApp.xcodeproj \
     -scheme iosApp \
     -destination 'generic/platform=iOS Simulator' \
     -configuration Debug \
     CODE_SIGNING_ALLOWED=NO \
     build
   ```

### 4. Web Setup & Deployment (Cloudflare Pages + Workers)
Sendrift Web (`webApp/` + `webSignaling/`) uses **Bun**, **Astro 5**, **React 19** (isolated to `/app`), and **WebRTC DataChannels** with Cloudflare Durable Objects signaling.

```bash
# Terminal 1: Signaling server (http://localhost:8787)
cd webSignaling && bun install && bun run dev

# Terminal 2: Web app & SEO landing hub (http://localhost:4321)
cd webApp && bun install && bun run dev
```

For full production deployment instructions on Cloudflare Pages and Cloudflare Workers, see [docs/WEB_DEPLOYMENT.md](docs/WEB_DEPLOYMENT.md).

### 5. Release CI/CD Setup (GitHub Actions)
Releases are triggered manually from the **Actions → Release** workflow (`workflow_dispatch` on `main`) with a `bump_type` choice (`patch`, `minor`, `major`, or `custom`). Initial release version starts at `1.0.0` and is injected dynamically across Android (`.apk`, `.aab`), macOS (`.dmg` arm64 + `Casks/sendrift-app.rb`), Windows (`.exe` x64), Linux (`.deb` x64), and iOS KMP tests + Release build verification.

Configure these in **Settings → Secrets and variables → Actions**:
- **Android Secrets (required):** `SIGNING_KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`
- **macOS Signing Secrets (optional):** `SIGNING_CERT_P12`, `SIGNING_CERT_PASSWORD` (if unset, falls back to ad-hoc signing; users can bypass Gatekeeper after installing to `/Applications` with `xattr -cr /Applications/Sendrift.app`)
- **Variable (optional):** `PLAY_VERSION_CODE_BASE` (defaults to `0`, added to `github.run_number`)
