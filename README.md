<div align="center">

![Sendrift - Peer-to-Peer File Transfer Without Cloud](docs/assets/sendrift-og-banner.jpg)

# Sendrift

**Direct peer-to-peer file, note, and link transfer across Android, iOS, macOS, Windows, Linux, and Web.**

No accounts. No cloud uploads. Local-first by design.

[Download Releases](https://github.com/Udean777/Sendrift/releases) · [Install Guide](docs/INSTALL.md) · [Architecture](docs/ARCHITECTURE.md) · [Project Setup](docs/SETUP.md)

</div>

---

## Features

| Feature | What it does |
|---|---|
| **Automatic Nearby Discovery** | Finds Sendrift devices on the same Wi-Fi/LAN automatically (`_sendrift._tcp` on native apps, auto-LAN rooms via signaling on Web and native), with manual **Pause / Resume** and **Refresh** controls. |
| **Cross-Network Room Codes** | Pair devices and browsers across different networks using a temporary 6-character room code or shareable invite link (`/app?room=XXXXXX`). |
| **Files, Media, Notes & Links** | Send single or multiple files, photos/videos, quick text notes, and URLs, with drag-and-drop and inline quick compose on Desktop and Web, plus Android Sharesheet support. |
| **Two-Way 4-Digit Verification** | Both sender and receiver confirm every transfer with a matching 4-digit code and a 45-second timeout. Incoming offers automatically receive `BUSY` while another transfer is running. |
| **Direct Peer-to-Peer & Relay Streaming** | Streams directly over local TCP (native), encrypted WebRTC DataChannels (Web), or flow-controlled WebSocket relay when bridging native ↔ Web or crossing networks—with live progress, per-file status, and throughput readouts. Files are never stored on a server. |
| **Background Transfers & Notifications** | Keeps transfers alive with an Android Foreground Service and rich offer/progress notifications, iOS Live Activities (Dynamic Island) and notification actions, and macOS menu bar tray + Dock reopen support. |
| **Local Transfer History** | Keeps transfer records strictly on your device (SQLite on native apps, IndexedDB on Web) with instant search, status and direction filtering, one-tap copy/open for text and links, individual deletion, and **Clear all**. |
| **Adaptive UI, Motion & Accessibility** | Responsive layout across portrait/landscape phones, tablets, desktop windows, and Web with light/dark themes, cross-platform motion with reduced-motion support, and keyboard/screen-reader accessibility. |
| **Transfer Feedback & Recovery** | Android shows contextual discovery and transfer states, branded snackbars, and confirmation for cancelling an active transfer or clearing history. Desktop shows shutdown progress and startup recovery. Web includes an interactive homepage demo, a 404 page, and workspace reload recovery. |

## Supported Platforms

- **Mobile:** Android (APK / AAB), iOS
- **Desktop:** macOS (Apple Silicon DMG / Homebrew), Windows (x64 EXE), Linux (x64 DEB)
- **Web:** Modern desktop and mobile browsers (PWA-ready)

## Documentation

| Document | Contents |
|---|---|
| [docs/INSTALL.md](docs/INSTALL.md) | End-user installation commands for macOS, Linux, Windows, Android, and iOS, plus SHA-256 verification |
| [docs/SETUP.md](docs/SETUP.md) | Local development prerequisites, platform build commands, signing setup, and GitHub Actions CI/CD |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | System architecture diagrams, wire protocol sequence, module layout, and tech stack |
| [docs/WEB_DEPLOYMENT.md](docs/WEB_DEPLOYMENT.md) | Deploying `webSignaling` (Cloudflare Workers) and `webApp` (Cloudflare Pages) |
