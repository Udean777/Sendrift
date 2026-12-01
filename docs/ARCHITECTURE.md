# Sendrift KMP Architecture

This document covers the internal architecture, protocol flows, module structure, tech stack, and CI/CD pipelines for Sendrift KMP. For features and local setup instructions, see the [README](../README.md).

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
├── docs/
│   └── ARCHITECTURE.md                 # Architecture, diagrams, project structure & CI/CD specs
├── scripts/
│   └── verify_before_push.sh           # Full local CI gate script
└── .github/workflows/
    ├── kmp-ci.yml                      # GitHub Actions CI (ktlint, tests, lint, Android & iOS builds)
    └── release.yml                     # Manual GitHub Release workflow (semver bump from 0.1.0, signed APK/AAB)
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

## CI & Release Pipelines

### Pull Request CI ([`.github/workflows/kmp-ci.yml`](../.github/workflows/kmp-ci.yml))
1. **Kotlin Quality, Tests & Android Build (`ubuntu-latest`)**
   - `./gradlew ktlintCheck --no-daemon`
   - `./gradlew :shared:testAndroidHostTest --no-daemon`
   - `./gradlew :androidApp:lintDebug --no-daemon` (`warningsAsErrors = true`)
   - `./gradlew :androidApp:assembleDebug :androidApp:assembleRelease --no-daemon`
2. **iOS KMP Tests & SwiftUI Build (`macos-15`)**
   - `./gradlew :shared:iosSimulatorArm64Test --no-daemon`
   - `xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -destination 'generic/platform=iOS Simulator' -configuration Debug CODE_SIGNING_ALLOWED=NO build`

### Manual Release Pipeline ([`.github/workflows/release.yml`](../.github/workflows/release.yml))
- **Trigger:** `workflow_dispatch` from `main` with `bump_type` (`patch`, `minor`, `major`, `custom`) and optional `custom_version`.
- **Versioning:** Starts at `0.1.0` when no `v*` tag exists; calculates `VERSION_NAME` and `VERSION_CODE` (`PLAY_VERSION_CODE_BASE` + `github.run_number`) and injects them dynamically into `androidApp` and `iosApp`.
- **Verification & Publish:** Validates APK/AAB signatures (`jarsigner`, `apksigner`, `zipalign`, `aapt2`), runs `:shared:iosSimulatorArm64Test` and iOS Release build verification, pushes the git tag, and creates a GitHub Release with APK, AAB, `Sendrift-latest.apk`, and `SHA256SUMS.txt`.
