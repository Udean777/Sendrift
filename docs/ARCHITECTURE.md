# Sendrift Architecture

> [← Back to README](../README.md) · [Installation](INSTALL.md) · [Development Setup](SETUP.md) · [Web Deployment](WEB_DEPLOYMENT.md)

This document covers the internal architecture, protocol flows, module structure, tech stack, and CI/CD pipelines for Sendrift across **Android**, **iOS**, **Desktop (macOS, Windows, Linux)**, and **Web**. For features, installation, and setup instructions, see [README.md](../README.md), [INSTALL.md](INSTALL.md), and [SETUP.md](SETUP.md).

The native app for iOS and iPadOS is not yet stable. We recommend using [Sendrift Web](https://sendrift.pages.dev/app) on iPhone and iPad.

---

## Architecture Overview

```mermaid
flowchart LR
    subgraph NativeUI["Native & Desktop UIs"]
        AndroidUI["androidApp<br/>Jetpack Compose + Foreground Service"]
        IosUI["iosApp<br/>SwiftUI + SKIE + Live Activities"]
        DesktopUI["desktopApp<br/>Compose Multiplatform JVM + Tray"]
    end

    subgraph Shared["shared / commonMain"]
        Store["SendriftTransferStore<br/>StateFlow & Events"]
        SM["TransferStateMachine<br/>MVI State & Intents"]
        Coord["Discovery & PeerSession<br/>Coordinators"]
        Repo["SqlDelightTransferHistoryRepository"]
        Comp["CompositeDiscoveryDriver &<br/>CompositePeerSessionTransport"]
        Wire["PeerWireProtocol · WebRelayBridge"]
        Sync["OfflineSyncEngine (optional)<br/>Queue + ConflictResolver"]
    end

    subgraph Platform["Platform Drivers (expect/actual)"]
        AndroidDrv["androidMain<br/>NsdManager · Socket · OkHttp · AndroidSqliteDriver"]
        IosDrv["iosMain<br/>NWBrowser/NWListener · NWConnection · Darwin · NativeSqliteDriver"]
        JvmDrv["jvmMain<br/>JmDNS · Socket · OkHttp · JdbcSqliteDriver"]
    end

    subgraph Web["Web & Signaling"]
        WebUI["webApp (/app)<br/>Astro 5 + React 19 + IndexedDB"]
        WebRTC["PeerTransferEngine<br/>WebRTC DataChannels + Relay"]
        Signal["webSignaling<br/>Cloudflare Worker + SignalingRoom / PrivateRelayRoom"]
    end

    AndroidUI --> Store
    IosUI --> Store
    DesktopUI --> Store
    Store --> SM
    Store --> Coord
    Store -. optional .-> Sync
    SM --> Repo
    Sync -.-> Repo
    Coord --> Comp
    Comp --> Wire
    Comp --> AndroidDrv
    Comp --> IosDrv
    Comp --> JvmDrv
    Wire <--> Signal
    WebUI --> WebRTC
    WebRTC <--> Signal
```

### Two-Way Confirmation & Transfer Sequence (LAN TCP)

```mermaid
sequenceDiagram
    autonumber
    actor Sender as Device A (Sender)
    participant WireA as PeerSessionTransport A
    participant WireB as PeerSessionTransport B
    actor Receiver as Device B (Receiver)

    Note over WireA,WireB: Foreground auto-discovery active (_sendrift._tcp)
    Sender->>Sender: Choose files -> ConfirmingSend dialog
    Sender->>WireA: ConfirmSend (generate 4-digit code)
    WireA->>WireB: TYPE_OFFER (sessionId, files, verificationCode)
    WireB->>Receiver: Global AwaitingApproval prompt (45s timeout)
    Receiver->>WireB: Accept (or Decline)
    WireB->>WireA: TYPE_RESPONSE (ACCEPTED / DECLINED / BUSY)
    loop For each file in session
        WireA->>WireB: TYPE_FILE_START -> TYPE_FILE_CHUNK* -> TYPE_FILE_END
        WireA-->>Sender: Live chunk progress & Mbps
        WireB-->>Receiver: Live chunk progress & saved file URI
    end
    WireB->>WireA: TYPE_SESSION_ACK
```

### WebRTC & Flow-Controlled Relay Signaling Sequence

```mermaid
sequenceDiagram
    autonumber
    actor PeerA as Browser / Native App A
    participant Signal as webSignaling (Worker + SignalingRoom DO)
    actor PeerB as Browser / Native App B

    Note over PeerA,PeerB: Automatic discovery by public IP hash or legacy 6-character room
    PeerA->>Signal: Upgrade /ws with device metadata in query parameters
    Signal-->>PeerA: welcome, peers
    PeerB->>Signal: Upgrade /ws with device metadata in query parameters
    Signal-->>PeerB: welcome, peers
    Signal-->>PeerA: peer-joined
    alt Browser <-> Browser (WebRTC)
        PeerA->>Signal: SDP offer / ICE candidates
        Signal->>PeerB: Forward SDP / ICE
        PeerA<<-->>PeerB: Encrypted WebRTC DataChannel (16 KiB chunks)
    else Native <-> Web or Restricted Network (WebSocket Relay)
        PeerA->>Signal: Binary relay envelope (peerId + offer/chunk)
        Signal->>PeerB: Forward binary relay envelope
        PeerB->>Signal: Flow-control ACK (every 512 KiB, 2 MiB window)
        Signal->>PeerA: Forward flow-control ACK
    end
```

WebSocket relay streams use chunks up to 64 KiB. The Worker applies cumulative room quotas of 64 MiB and 2,048 frames alongside per-window quotas. Private and legacy relay rooms persist cumulative usage before forwarding, so the room budget survives Durable Object eviction. A private pair keeps its budget until it expires. A legacy room clears its budget when its expiry alarm finds no live peers. Automatic discovery and legacy code rooms use separate TLS connections to the Worker.

### Private relay

Private invitations pair two participants for relay v2. The Worker creates one opaque
admission token per participant and binds the sockets to one SQLite Durable Object.
Admission tokens expire after 10 minutes and rotate to a separate resume credential
when redeemed. Clients can share the private invitation as a link or invitation code.
The web app also supports displaying and scanning the invitation QR code. The intentionally shared encryption key stays on the devices.

Both participants prove possession of the key before either appears as a transfer
target. HKDF derives separate AES-GCM keys for each direction and reconnect, using
the participants' fresh connection IDs. The private room forwards authenticated,
encrypted signaling frames. Two browser peers can then use a direct WebRTC data
channel. Relayed transfer contents and control messages remain encrypted through
the Worker. Recipient approval still precedes file, media, note, and link contents.

The Worker's origin allowlist and the `X-Sendrift-Client: native` compatibility
marker are transport policies, not authentication. Native apps cannot send an
`Origin` header, so that marker only restores compatibility; any client can send
it, and no authorization decision may depend on it.

### Optional Offline-First History Sync Sequence

When `syncBaseUrl` is configured in `sendriftSharedModule`, `OfflineSyncEngine` synchronizes local SQLDelight history records with a remote sync API (disabled by default in local-first mode):

```mermaid
sequenceDiagram
    autonumber
    participant UI as History UI
    participant Store as SendriftTransferStore
    participant DB as SQLDelight (history + pending_sync_ops)
    participant Engine as OfflineSyncEngine
    participant API as Ktor SendriftSyncApi

    UI->>Store: Transfer completes / DeleteHistoryRecord
    Store->>DB: Persist locally & enqueue SyncOperation
    UI->>Store: SyncNow
    Store->>Engine: sync()
    Engine->>API: POST /v1/transfers/sync (pending operations)
    API-->>Engine: Accepted IDs + Conflicts + Server Timestamp
    Engine->>DB: Apply ConflictResolver & remove acked ops
    Engine->>API: GET /v1/transfers/history?since=...
    API-->>Engine: Remote delta records
    Engine->>DB: Upsert delta records
    Engine-->>Store: SyncResult.Success
```

---

## Project Structure

```text
sendrift-kmp/
├── shared/
│   ├── build.gradle.kts
│   └── src/
│       ├── commonMain/
│       │   ├── kotlin/id/sendrift/com/
│       │   │   ├── core/
│       │   │   │   ├── database/       # DatabaseDriverFactory expect/actual
│       │   │   │   ├── di/             # Koin shared modules & iOS/Desktop containers
│       │   │   │   ├── network/        # Ktor HttpClient, token refresh, retry, Sync API
│       │   │   │   ├── sync/           # OfflineSyncEngine, PendingSyncQueue, ConflictResolver
│       │   │   │   ├── time/           # Multiplatform Clock
│       │   │   │   └── util/           # Shared enum parsing helpers
│       │   │   └── features/transfer/
│       │   │       ├── domain/         # Entities, DiscoveryStatus, RelayDiscovery, State, Drivers
│       │   │       ├── data/           # PeerWireProtocol, WebRelayBridge, CompositeDrivers, SQLDelight repo
│       │   │       └── presentation/   # TransferStateMachine, Store, Coordinators, Formatters, Recorder
│       │   └── sqldelight/             # SendriftDatabase.sq schema & migrations
│       ├── androidMain/                # NsdManager discovery, Socket P2P, OkHttp, AndroidSqliteDriver
│       ├── iosMain/                    # NWBrowser/NWListener discovery, NWConnection P2P, Darwin, NativeSqliteDriver
│       ├── jvmMain/                    # JmDNS discovery, Socket P2P, OkHttp, JdbcSqliteDriver, DesktopSendrift
│       ├── commonTest/                 # State machine, store, wire protocol, relay, sync & formatter tests
│       └── jvmTest/                    # JVM database, DI & transport tests
├── androidApp/                         # Jetpack Compose UI, ForegroundService, Notifications, Sharesheet
├── desktopApp/                         # Compose Multiplatform JVM app, macOS Tray/Dock, native installers
├── iosApp/
│   ├── iosApp/                         # SwiftUI UI, Motion, Overlays, TransferNotifications, Xcode project
│   ├── TransferActivity/               # iOS Live Activity & Dynamic Island Widget Extension
│   └── TransferActivityShared/         # Shared ActivityAttributes for Live Activities
├── webApp/                             # Astro 5 site + React 19 /app workspace (WebRTC, IndexedDB, Vitest)
├── webSignaling/                       # Cloudflare Worker + Durable Objects (SignalingRoom, PrivateRelayRoom, DiscoveryMetrics)
├── Casks/sendrift-app.rb               # Homebrew Cask formula for macOS Apple Silicon DMG
├── docs/                               # ARCHITECTURE.md, INSTALL.md, SETUP.md, WEB_DEPLOYMENT.md
├── DESIGN.md                           # Cross-platform UI guidelines and theme references
├── Makefile                            # Unified local dev & verification targets (web, android, desktop, ios, check)
├── scripts/
│   ├── install-linux.sh                # One-line Linux .deb installer
│   ├── install-macos.sh                # One-line macOS .dmg installer
│   └── verify_before_push.sh           # KMP, Android & iOS local CI gate script
└── .github/workflows/
    ├── android-ci.yml                  # PR CI: ktlint, shared Android host tests, Android lint & APK builds
    ├── ios-ci.yml                      # PR CI: ktlint, shared iOS Simulator tests & SwiftUI Simulator build
    ├── desktop-ci.yml                  # PR CI: ktlint, JVM tests & packaging for macOS DMG, Windows EXE, Linux DEB
    ├── web-ci.yml                      # PR/Push CI: webSignaling & webApp typecheck, tests, build, SEO gate
    ├── web-deploy.yml                  # Auto-deploy webSignaling (Workers) & webApp (Pages) on main
    └── release.yml                     # Manual GitHub Release (Android APK/AAB, Desktop DMG/EXE/DEB, iOS check, SHA256SUMS)
```

---

## UI feedback and recovery

- Android routes transient messages through one Material 3 snackbar host shared by the compact and wide layouts. Nearby, Transfers, and History render persistent states from the existing presentation store. A cancellation dialog for a running or paused transfer is tied to the session ID, which the shared state machine also checks when it handles the action.
- Desktop renders startup failure and shutdown in the window shell, outside the transfer workspace. On macOS, launching the packaged bundle provides the Sendrift identity for system prompts. Window reopen integration can keep the process alive when the window is hidden.
- iOS and desktop use lazy peer layouts. iOS keys peer items by device ID and applies the platform Reduce Motion preference to the peer, filter, and progress transitions.
- Astro renders the public pages, homepage demo markup, and static `404.html`. The homepage demo adds a scoped script. The React workspace wraps its UI in an error boundary that offers a page reload if rendering fails.

## Tech Stack

| Layer | Technology |
|---|---|
| Shared Core | Kotlin Multiplatform (`2.5.0`), Coroutines & `StateFlow` |
| Shared UI | Compose Multiplatform (`1.13.0`), Material 3, Phosphor Icons, Compose Resources (`android`, `jvm`, `ios`, `wasmJs`) |
| Android Host & Background | Thin Activity host, Foreground Service & Notifications |
| Desktop Host & Packaging | Thin Window/Tray host, `jpackage` (DMG / EXE / DEB) |
| iOS Host & Bridge | Thin SwiftUI `UIViewControllerRepresentable` wrapper, ActivityKit (Live Activities), Touchlab **SKIE** (`0.10.17`) |
| Web Site & `/app` Shell | Astro 7.5 (static SEO pages), Tailwind CSS v4, `/app` mounts `:composeApp` Wasm bundle |
| Web Signaling | Cloudflare Workers & Durable Objects (`SignalingRoom` WebSocket Hibernation, `PrivateRelayRoom`, `DiscoveryMetrics`), TypeScript, Bun (`1.4.5`) |
| Dependency Injection | Koin (`koin-core` `4.2.2`) |
| Local Persistence | SQLDelight 2 (`2.4.1`, `SendriftDatabase`) on native/desktop; IndexedDB on Web |
| Networking & Serialization | Ktor Client (`3.6.2`, `OkHttp` / `Darwin` / `Js` / WebSockets), `kotlinx.serialization` |
| LAN Discovery & P2P | Android `NsdManager` + `Socket` / iOS `Network.framework` (`NWBrowser`, `NWListener`, `NWConnection`) / Desktop `JmDNS` (`3.6.5`) + `Socket` |
| Code Quality & CI | `ktlint` (`15.0.1`), Kotlin `allWarningsAsErrors`, Android Lint (`warningsAsErrors`), Vitest, GitHub Actions |

---

## CI & Release Pipelines

### Pull Request & Push CI
Each platform CI workflow triggers only when its own files or shared dependencies change:
1. **Android CI ([`.github/workflows/android-ci.yml`](../.github/workflows/android-ci.yml))**
   - Runs on `ubuntu-latest` for `androidApp/**`, shared common/Android code (`shared/**`, `composeApp/**`), and Gradle config: `ktlintCheck`, `:shared:testAndroidHostTest`, `:androidApp:lintDebug` (`warningsAsErrors = true`), `:androidApp:assembleDebug`, `:androidApp:assembleRelease`.
2. **iOS CI ([`.github/workflows/ios-ci.yml`](../.github/workflows/ios-ci.yml))**
   - Runs on `macos-15` for `iosApp/**`, shared common/iOS code (`shared/**`, `composeApp/**`), and Gradle config: `ktlintCheck`, `:shared:iosSimulatorArm64Test`, and `xcodebuild` Simulator Debug build (`:composeApp:embedAndSignAppleFrameworkForXcode`).
3. **Desktop CI ([`.github/workflows/desktop-ci.yml`](../.github/workflows/desktop-ci.yml))**
   - Matrix across `macos-15` (ARM64 `.dmg`), `windows-2025` (X64 `.exe` via WiX 3), and `ubuntu-24.04` (X64 `.deb` via `fakeroot`) for `desktopApp/**`, shared common/JVM code (`shared/**`, `composeApp/**`), and Gradle config, running `ktlintCheck` (Linux) and `:shared:jvmTest :desktopApp:packageDistributionForCurrentOS`.
4. **Web CI ([`.github/workflows/web-ci.yml`](../.github/workflows/web-ci.yml))**
   - Runs for `webApp/**`, `webSignaling/**`, and shared common/Wasm code (`shared/**`, `composeApp/**`).
   - `webSignaling`: `bun run typecheck`, `bun run test`, and `wrangler deploy --dry-run`.
   - `webApp`: `:shared:wasmJsBrowserTest`, `:composeApp:wasmJsBrowserDistribution`, `bun run sync:wasm`, `bun run typecheck`, `bun run test`, `bun run build`, and `bun run verify:seo`.

### Web & Signaling Deployment ([`.github/workflows/web-deploy.yml`](../.github/workflows/web-deploy.yml))
- **Trigger:** Automatic on pushes to `main` touching `webApp/**` or `webSignaling/**`, or manual `workflow_dispatch`.
- **Flow:** Typechecks and tests `webSignaling`, deploys the Cloudflare Worker + Durable Objects, verifies `/health`, then builds and deploys `webApp` to Cloudflare Pages with the deployed `wss://.../ws` signaling URL.

### Manual Release Pipeline ([`.github/workflows/release.yml`](../.github/workflows/release.yml))
- **Trigger:** `workflow_dispatch` from `main` with `bump_type` (`patch`, `minor`, `major`, `custom`) and optional `custom_version`.
- **Versioning:** Starts at `1.0.0` when no `v*` tag exists (`MAJOR >= 1` required for macOS `jpackage`); calculates `VERSION_NAME` and `VERSION_CODE` (`PLAY_VERSION_CODE_BASE` + `github.run_number`) and embeds `PUBLIC_SIGNALING_URL` / `SENDRIFT_SIGNALING_URL` into all native/desktop builds.
- **Verification & Publish:** Validates Android APK/AAB signatures (`jarsigner`, `apksigner`, `zipalign`, `aapt2`), runs iOS tests and Release build verification, packages macOS `.dmg` (arm64, with ad-hoc or P12 code signing), Windows `.exe` (x64), and Linux `.deb` (x64), updates `Casks/sendrift-app.rb`, generates unified `SHA256SUMS.txt`, pushes the `v<version>` git tag, and publishes the GitHub Release.
