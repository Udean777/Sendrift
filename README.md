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
| **Automatic Nearby Discovery** | Finds Sendrift devices on the same Wi-Fi/LAN automatically (`_sendrift._tcp` on native apps, auto-LAN rooms on Web), with manual **Pause / Resume** and **Refresh** controls. |
| **Cross-Network Room Codes** | Pair browsers across different networks using a temporary 6-character room code or shareable invite link. |
| **Files, Media, Notes & Links** | Send single or multiple files, photos/videos, quick text notes, and URLs, with drag-and-drop and inline quick compose on Desktop and Web. |
| **Two-Way 4-Digit Verification** | Both sender and receiver confirm every transfer with a matching 4-digit code and a 45-second timeout. Incoming offers automatically receive `BUSY` while another transfer is running. |
| **Direct Peer-to-Peer Streaming** | Streams directly over local TCP (native) or encrypted WebRTC DataChannels (Web) with live progress, per-file status, and throughput readouts. Files are never stored on a server. |
| **Local Transfer History** | Keeps transfer records strictly on your device (SQLite on native apps, IndexedDB on Web) with instant search, status filtering, one-tap copy/open for text and links, and record deletion. |
| **Adaptive Light & Dark UI** | Responsive layout across portrait and landscape phones, tablets, and resizable desktop windows with light and dark themes. |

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
