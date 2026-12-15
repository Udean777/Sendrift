# Local Development & CI/CD Setup

> [← Back to README](../README.md) · [Installation](INSTALL.md) · [Architecture](ARCHITECTURE.md) · [Web Deployment](WEB_DEPLOYMENT.md)

This guide covers building, running, signing, and releasing Sendrift locally and through GitHub Actions. For end-user installation instructions, see [INSTALL.md](INSTALL.md). For system design and protocol flows, see [ARCHITECTURE.md](ARCHITECTURE.md).

## Prerequisites

- **JDK 17+** (required for Android, Desktop, and shared KMP builds)
- **Android SDK** (`compileSdk 37`, `minSdk 24`) for Android builds
- **macOS with Xcode 16.2+** for iOS builds and simulator tests targeting iOS 18.2 or later
- **Bun 1.4.5+** for `webApp` and `webSignaling`

## 1. Clone and Verify

```bash
git clone https://github.com/Udean777/Sendrift.git
cd Sendrift

# Run the standard local checks for Web, KMP, Android, and Desktop
make check

# Or run the KMP/Android/iOS pre-push gate
bash scripts/verify_before_push.sh
```

The root [`Makefile`](../Makefile) also provides shortcuts using your auto-detected LAN IP (`LAN_IP`):

- `make ip` — Print detected `LAN_IP`, signaling URL, and Web App URL
- `make dev` — Run `webSignaling`, `webApp`, Android (if connected via `adb`), and Desktop together
- `make web` — Run `webSignaling` + `webApp` together (`make web-signal` / `make web-app` individually)
- `make android` / `make desktop` — Launch Android or Desktop connected to the local signaling server
- `make ios` (`make ios-sim` / `make ios-device` / `make ios-list`) — Build and launch on iOS device or Simulator

## 2. Android

```bash
# Build Debug APK
./gradlew :androidApp:assembleDebug

# Build Release APK (unsigned unless a signing keystore is configured)
./gradlew :androidApp:assembleRelease
```

For local signed Release builds, create `keystore.properties` in the project root (ignored by Git):

```properties
storeFile=keystores/sendrift-release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

You can also pass `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, `VERSION_CODE`, `VERSION_NAME`, and `SENDRIFT_SIGNALING_URL` as environment variables.

## 3. Desktop (macOS, Windows, Linux)

```bash
# Run the macOS app bundle with the Sendrift identity
make desktop

# Run directly on Windows or Linux
./gradlew :desktopApp:run

# Package native installers on the matching host OS
./gradlew :desktopApp:packageDmg   # macOS
./gradlew :desktopApp:packageExe   # Windows (requires WiX Toolset v3)
./gradlew :desktopApp:packageDeb   # Linux (requires fakeroot)
```

To connect the desktop app to a deployed Web signaling relay, use `make desktop SIGNALING_URL=wss://.../ws`. For direct Gradle commands, pass `SENDRIFT_SIGNALING_URL` as an environment variable or `-PsendriftSignalingUrl=wss://.../ws`.

On macOS, `make desktop` and `make dev` open the `Sendrift.app` bundle so macOS can attribute permission prompts to Sendrift. Use the bundle when checking the Local Network prompt. A direct JVM launch from Gradle or an IDE can appear under the Java process.

On macOS, closing the window hides it when Dock reopen or menu bar integration is available. Use the Dock icon or **Open Sendrift** in the menu bar to reopen it. **Quit Sendrift** or **⌘Q** stops discovery and transfers. Closing the window quits on platforms without reopen integration. While a visible window is shutting down, it shows **Closing Sendrift** and a progress indicator. If startup fails, use **Close app** and relaunch.

## UI smoke checks

- **Android:** Check Nearby pause/resume, empty History and filter reset, and Back dismissal of **Clear transfer history?** with disposable test records. Test active-transfer cancellation with a second peer. Check compact and wide layouts, Android 12L and Android 13+ clipboard feedback, large text, TalkBack, and animator duration scale zero.
- **iOS:** Check peer insertion and removal, history filter selection, and transfer progress with Reduce Motion enabled and disabled.
- **Desktop:** Test the platform's window close and quit paths separately. On macOS use the app bundle for the Local Network prompt and verify Dock or menu bar reopen.
- **Web:** Check the homepage demo with keyboard and reduced motion, then run the [404 and workspace checks](WEB_DEPLOYMENT.md#4-discovery-and-transfer-verification).

## 4. iOS and iPadOS

The native app for iOS and iPadOS is not yet stable. We recommend using [Sendrift Web](https://sendrift.pages.dev/app) on iPhone and iPad. The following steps are for development and testing.

Use an iOS 18.2 or later simulator runtime or a physical device running iOS 18.2 or later.

1. For physical device signing, create `iosApp/Configuration/Local.xcconfig` (ignored by Git) or set `TEAM_ID` locally in `iosApp/Configuration/Config.xcconfig`.
2. Open `iosApp/iosApp.xcodeproj` in Xcode and run the `iosApp` scheme, or build for the Simulator from the CLI:

```bash
xcodebuild \
  -project iosApp/iosApp.xcodeproj \
  -scheme iosApp \
  -destination 'generic/platform=iOS Simulator' \
  -configuration Debug \
  CODE_SIGNING_ALLOWED=NO \
  build
```

## 5. Web & Signaling (Local Dev)

Sendrift Web (`webApp/` + `webSignaling/`) uses Bun, Astro 5, React 19 (isolated to `/app`), and WebRTC DataChannels with Cloudflare Durable Objects signaling.

```bash
# Terminal 1: Signaling server (http://localhost:8787)
cd webSignaling && bun install && bun run dev

# Terminal 2: Web app and landing site (http://localhost:4321)
cd webApp && bun install && bun run dev
```

For Cloudflare Workers and Cloudflare Pages deployment (manual and GitHub Actions), see [WEB_DEPLOYMENT.md](WEB_DEPLOYMENT.md).

## 6. Release CI/CD (GitHub Actions)

Native releases are triggered manually from **Actions -> Release** (`.github/workflows/release.yml`, `workflow_dispatch` on `main`) with `bump_type` (`patch`, `minor`, `major`, or `custom`). Initial release version starts at `1.0.0` and is injected into Android (`.apk`, `.aab`), macOS (`.dmg` arm64 + `Casks/sendrift-app.rb`), Windows (`.exe` x64), Linux (`.deb` x64), and iOS KMP tests + Release build verification.

Web and signaling deployments run automatically on pushes to `main` touching `webApp/**` or `webSignaling/**` via `.github/workflows/web-deploy.yml`.

Configure these in **Settings -> Secrets and variables -> Actions**:

- **Android Secrets (required for Release):** `SIGNING_KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`
- **Cloudflare Secrets (required for Web deploy):** `CLOUDFLARE_API_TOKEN` (Workers Scripts: Edit + Cloudflare Pages: Edit) and `CLOUDFLARE_ACCOUNT_ID`, set as repository secrets or in both deployment environments
- **macOS Signing Secrets (optional):** `SIGNING_CERT_P12`, `SIGNING_CERT_PASSWORD` (if unset, macOS falls back to ad-hoc signing; users can clear quarantine with `xattr -cr /Applications/Sendrift.app`)
- **Repository Variables (optional):**
  - `PLAY_VERSION_CODE_BASE` (defaults to `0`, added to `github.run_number`)
  - `PUBLIC_SIGNALING_URL` or `SENDRIFT_SIGNALING_URL` (the same Worker for official web, Android, iOS, and desktop builds)
  - `CLOUDFLARE_PAGES_PROJECT`, `PUBLIC_SITE_URL`, `ALLOWED_ORIGINS` (see [WEB_DEPLOYMENT.md](WEB_DEPLOYMENT.md))
