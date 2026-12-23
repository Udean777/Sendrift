<div align="center">

<img src="webApp/public/apple-touch-icon.png" alt="Sendrift logo" width="96" height="96">

# Sendrift

**Local peer-to-peer file, note, and link sharing across Android, macOS, Windows, Linux, and Web.**

No accounts, no cloud storage. Discover nearby devices on your Wi-Fi or pair across networks with an end-to-end encrypted private invitation.

[![Latest release](https://img.shields.io/github/v/release/Udean777/Sendrift?style=flat-square&label=Latest%20release&logo=github)](https://github.com/Udean777/Sendrift/releases/latest)
[![Web App](https://img.shields.io/badge/Sendrift%20Web-sendrift.pages.dev-B83A21?style=flat-square)](https://sendrift.pages.dev/app)

[Quick Start](#quick-start) · [Install](#install) · [Previews](#previews) · [Features](#features) · [Documentation](#documentation)

</div>

---

## Quick Start

Use Sendrift instantly in your browser or install it on your device:

- **Any browser (no install):** Open **[sendrift.pages.dev/app](https://sendrift.pages.dev/app)** — or install it as a standalone [Web App (PWA)](docs/INSTALL.md#install-sendrift-web-as-an-app-pwa) on Android, iPhone, iPad, or macOS.
- **macOS (Homebrew):**
  ```bash
  brew tap Udean777/sendrift https://github.com/Udean777/Sendrift.git && brew install --cask Udean777/sendrift/sendrift-app
  ```
- **macOS (one-line installer):**
  ```bash
  curl -fsSL https://raw.githubusercontent.com/Udean777/Sendrift/main/scripts/install-macos.sh | bash
  ```
- **Linux (Debian / Ubuntu one-line installer):**
  ```bash
  curl -fsSL https://raw.githubusercontent.com/Udean777/Sendrift/main/scripts/install-linux.sh | bash
  ```

### Send your first file

1. Open Sendrift on both devices. Pick a nearby device on the same network, or create a **private invitation** to connect across networks.
2. Choose files, folders, notes, or links to send.
3. Match the **4-digit verification code** on both screens and tap **Accept**.

---

## Install

| Platform | Recommended | Notes |
| --- | --- | --- |
| **Web / PWA** | [Open Sendrift Web](https://sendrift.pages.dev/app) | Installable as a standalone app on [Android, iOS, and macOS](docs/INSTALL.md#install-sendrift-web-as-an-app-pwa). |
| **Android** | [Download APK](https://github.com/Udean777/Sendrift/releases/latest/download/Sendrift-latest.apk) · [Android Guide](docs/INSTALL.md#android) | Native LAN transfers, foreground service, and system Share Sheet. Or use the [Android PWA](docs/INSTALL.md#install-sendrift-web-as-an-app-pwa). |
| **macOS** | [DMG / Homebrew / CLI](docs/INSTALL.md#macos-apple-silicon-arm64-macos-13) | Apple Silicon (`arm64`, macOS 13+). Menu bar & Dock reopen integration. |
| **Windows** | [EXE Installer](docs/INSTALL.md#windows-x64) | Windows 10 / 11 (`x64`). |
| **Linux** | [DEB / CLI Installer](docs/INSTALL.md#linux-debian--ubuntu-x86_64) | Debian / Ubuntu (`x86_64`). |
| **iOS & iPadOS** | [Sendrift Web (PWA)](https://sendrift.pages.dev/app) | Native app is not yet stable. [Add to Home Screen guide](docs/INSTALL.md#install-sendrift-web-as-an-app-pwa) · [Xcode build](docs/INSTALL.md#ios-build-from-source-via-xcode). |

---

## Previews

[Watch the cross-platform demo](webApp/public/previews/sendrift-showcase.mp4) · A browser sends a note to an iPhone 17 Pro simulator. The iPhone sends a photo to a Mac over Wi-Fi. The tour then covers transfer history, sharing options, connection settings, and themes.

<div align="center">

<img src="docs/assets/preview-desktop.gif" alt="Sendrift for macOS receiving a photo from an iPhone, previewing it in History, and switching themes" width="780">
<br>
<sub><strong>Desktop (macOS)</strong> — Verify the code, receive a photo from an iPhone, and open it in History.</sub>

<br><br>

<table>
  <tr>
    <th align="center">Tablet (iPad Pro 11-inch)</th>
    <th align="center">Mobile (iPhone 17 Pro)</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/assets/preview-tablet.gif" alt="Sendrift on iPad Pro sending a photo to a Mac over Wi-Fi, then previewing it in History" width="263"></td>
    <td align="center"><img src="docs/assets/preview-mobile.gif" alt="Sendrift on iPhone receiving a note from the web, sending a photo to macOS, and reviewing transfer history" width="176"></td>
  </tr>
  <tr>
    <td align="center"><sub><a href="docs/assets/ipad-to-mac.mp4">Watch the iPad → Mac transfer</a></sub></td>
    <td align="center"><sub><a href="webApp/public/previews/sendrift-mobile.webm">Watch the iOS preview</a></sub></td>
  </tr>
</table>

</div>

---

## Features

- **Nearby & cross-network discovery:** Auto-discover peers on local Wi-Fi (mDNS/NSD/Network.framework on native, IP-hashed signaling on web) or pair across networks with expiring **private invitations**.
- **Direct & encrypted:** Native apps transfer directly over LAN TCP; browsers use WebRTC DataChannels. When a relay is required, payloads are forwarded without server persistence—and private invitations use end-to-end AES-GCM encryption.
- **Files, folders, notes & links:** Send multiple files together, share from the Android Share Sheet, drag-and-drop on desktop/web, or send quick notes and links.
- **Two-way verification:** Every transfer displays a 4-digit code and requires explicit recipient approval within 45 seconds.
- **Local-first history:** Search and filter past transfers, copy notes, or reopen links locally with SQLDelight (native) and IndexedDB (web).

---

## Documentation

### User Guides
- **[Installation Guide](docs/INSTALL.md)** — Native installers, PWA walkthrough videos (Android, iOS, macOS), and `SHA256SUMS.txt` verification.

### Architecture & Development
- **[Architecture](docs/ARCHITECTURE.md)** — KMP module map, LAN TCP / WebRTC / Private Relay sequence diagrams, and CI/CD pipelines.
- **[Local Development & CI/CD Setup](docs/SETUP.md)** — Building Android, Desktop, iOS, and Web locally, signing, and `Makefile` shortcuts.
- **[Web & Signaling Deployment](docs/WEB_DEPLOYMENT.md)** — Running and deploying `webApp` (Cloudflare Pages) and `webSignaling` (Cloudflare Workers + Durable Objects).
