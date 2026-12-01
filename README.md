# Sendrift KMP

Sendrift is a Kotlin Multiplatform (KMP) peer-to-peer local network file transfer and transfer-history application targeting **Android** (Jetpack Compose) and **iOS** (SwiftUI), built around a shared `commonMain` core with offline-first sync and lifecycle-safe reactive state bridging.

---

## Key Capabilities

- **Foreground Auto-Discovery & Continuous Advertising**
  - Automatically advertises and scans for nearby Sendrift peers (`_sendrift._tcp`) whenever the app is in the foreground (`NsdManager` + `ConnectivityManager.NetworkCallback` on Android; `Network.framework` `nw_browser` / `nw_listener` Bonjour on iOS).
  - Keeps discovery active across tab switches and active transfers, pauses cleanly in the background, and provides manual **Pause / Resume** and **Refresh** controls.
- **Two-Way Transfer Confirmation (Sender & Receiver)**
  - **Sender (Device A):** Prompts a confirmation sheet/dialog (`ConfirmingSend`) before dispatching an offer, followed by a live `WaitingForPeerApproval` state with a 4-digit verification code and a cancel option.
  - **Receiver (Device B):** Displays a global incoming request prompt (`AwaitingApproval`) across all tabs with sender details, file summary, 4-digit verification code, 45-second timeout, and automatic `BUSY` rejection for concurrent offers.
- **Chunked LAN Peer-to-Peer Streaming**
  - Binary length-prefixed TCP framing (`PeerWireProtocol`) over native platform sockets (`ServerSocket`/`Socket` on Android, `nw_listener`/`nw_connection` on iOS).
  - Streams files in chunks directly from platform file pickers (`OpenMultipleDocuments` / SwiftUI `.fileImporter`) and saves received files to `Download/Sendrift` (Android) or `Documents/Sendrift` exposed in the Files app (iOS).
- **Offline-First History & Cloud Sync Engine**
  - Local SQLDelight persistence (`SendriftDatabase`) with instant search, status filtering, and optimistic deletes.
  - Durable `PendingSyncQueue`, deterministic `ConflictResolver`, and Ktor `HttpClient` with Bearer token refresh and exponential backoff retries.

---

## Architecture Overview

```mermaid
flowchart LR
    subgraph UI["Thin Native UIs"]
        AndroidUI["androidApp<br/>Jetpack Compose"]
        IosUI["iosApp<br/>SwiftUI + SKIE"]
    end

    subgraph Shared["shared / commonMain"]
        Store["SendriftTransferStore<br/>StateFlow & Events"]
        SM["TransferStateMachine<br/>MVI State & Intents"]
        Sync["OfflineSyncEngine<br/>Queue + ConflictResolver"]
        Repo["SqlDelightTransferHistoryRepository"]
        Wire["PeerWireProtocol"]
    end

    subgraph Platform["Platform Drivers (expect/actual)"]
        AndroidDrv["androidMain<br/>NsdManager · TCP Socket · OkHttp · AndroidSqliteDriver"]
        IosDrv["iosMain<br/>NWBrowser/NWListener · NWConnection · Darwin · NativeSqliteDriver"]
    end

    AndroidUI --> Store
    IosUI --> Store
    Store --> SM
    Store --> Sync
    SM --> Repo
    Sync --> Repo
    SM --> Wire
    SM --> AndroidDrv
    SM --> IosDrv
```

### Two-Way Confirmation & Transfer Sequence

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

### Offline-First History Sync Sequence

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
│       │   │   │   ├── di/             # Koin shared modules & containers
│       │   │   │   ├── network/        # Ktor HttpClient, token refresh, retry, Sync API
│       │   │   │   ├── sync/           # OfflineSyncEngine, PendingSyncQueue, ConflictResolver
│       │   │   │   └── time/           # Multiplatform Clock
│       │   │   └── features/transfer/
│       │   │       ├── domain/         # Entities, DiscoveryStatus, TransferState/Intent, Drivers
│       │   │       ├── data/           # PeerWireProtocol, SQLDelight repo, discovery factory
│       │   │       └── presentation/   # TransferStateMachine, SendriftTransferStore, Contract
│       │   └── sqldelight/             # SendriftDatabase.sq schema & queries
│       ├── androidMain/                # NsdManager discovery, ServerSocket/Socket P2P, OkHttp, SQLite
│       ├── iosMain/                    # NWBrowser/NWListener discovery, NWConnection P2P, Darwin, SQLite
│       └── commonTest/                 # State machine, store, wire protocol, sync & HTTP client tests
├── androidApp/                         # Jetpack Compose UI, R8 release config, AndroidManifest
├── iosApp/                             # SwiftUI UI, Info.plist permissions, Xcode project
├── scripts/
│   └── verify_before_push.sh           # Full local CI gate script
└── .github/workflows/
    └── kmp-ci.yml                      # GitHub Actions CI (ktlint, tests, lint, Android & iOS builds)
```

---

## Tech Stack

| Layer | Technology |
|---|---|
| Shared Core | Kotlin Multiplatform (`commonMain`), Coroutines & `StateFlow` |
| Android UI | Jetpack Compose, Material 3, Lifecycle Compose |
| iOS UI & Bridge | SwiftUI, Observation, Touchlab **SKIE** |
| Dependency Injection | Koin (`koin-core`) |
| Local Persistence | SQLDelight 2 (`SendriftDatabase`) |
| Networking & Serialization | Ktor Client (`OkHttp` / `Darwin`), `kotlinx.serialization` |
| LAN Discovery & P2P | Android `NsdManager` + `java.net.Socket` / iOS `Network.framework` (`NWBrowser`, `NWListener`, `NWConnection`) |
| Code Quality & CI | `ktlint`, Kotlin `allWarningsAsErrors`, Android Lint (`warningsAsErrors`), GitHub Actions |

---

## CI & Quality Gate

Every Pull Request triggers [`.github/workflows/kmp-ci.yml`](.github/workflows/kmp-ci.yml) across two parallel pipelines:

1. **Kotlin Quality, Tests & Android Build (`ubuntu-latest`)**
   - `./gradlew ktlintCheck --no-daemon`
   - `./gradlew :shared:testAndroidHostTest --no-daemon`
   - `./gradlew :androidApp:lintDebug --no-daemon` (with `warningsAsErrors = true`)
   - `./gradlew :androidApp:assembleDebug :androidApp:assembleRelease --no-daemon` (verifies R8 shrinking & resource shrinking)
2. **iOS KMP Tests & SwiftUI Build (`macos-15`)**
   - `./gradlew :shared:iosSimulatorArm64Test --no-daemon`
   - `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' -configuration Debug CODE_SIGNING_ALLOWED=NO build`

---

## Running & Building Locally

### Prerequisites
- JDK 17+
- Android SDK (compileSdk 37 / minSdk 24)
- macOS with Xcode 16+ (for iOS builds and tests)

### Run Full Verification Locally
```bash
bash scripts/verify_before_push.sh
```

### Android
```bash
# Debug APK
./gradlew :androidApp:assembleDebug

# Release APK (minified & resource-shrunk)
./gradlew :androidApp:assembleRelease
```

### iOS
1. For physical device signing, create `iosApp/Configuration/Local.xcconfig` (ignored by Git) or set `TEAM_ID` in `iosApp/Configuration/Config.xcconfig` locally.
2. Open `iosApp/iosApp.xcodeproj` in Xcode and run the `iosApp` scheme, or build for Simulator from CLI:
   ```bash
   xcodebuild \
     -project iosApp/iosApp.xcodeproj \
     -scheme iosApp \
     -destination 'generic/platform=iOS Simulator' \
     -configuration Debug \
     CODE_SIGNING_ALLOWED=NO \
     build
   ```
