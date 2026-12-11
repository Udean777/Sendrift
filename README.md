<div align="center">

![Sendrift - Peer-to-Peer File Transfer Without Cloud](docs/assets/sendrift-og-banner.jpg)

# Sendrift

**Send files between your phone and computer.**

Open Sendrift on both devices to send files, notes, and links without an account. Compare the 4-digit code on both screens before accepting a transfer.

[Get Sendrift on GitHub](https://github.com/Udean777/Sendrift/releases) · [Install guide](docs/INSTALL.md) · [Architecture](docs/ARCHITECTURE.md) · [Project setup](docs/SETUP.md)

</div>

---

## Features

| Feature | What it does |
|---|---|
| Find nearby devices | Open Sendrift on devices on the same network. You can pause discovery or refresh the device list. |
| Connect across networks | Join the same room with a 6-character code or invite link. |
| Send files, notes, and links | Drop files into Sendrift on desktop or web, or share from the Android share menu. You can send several files together. |
| Check who you’re sending to | Compare the 4-digit code on both screens. The recipient has 45 seconds to approve the request. |
| Follow the transfer | See the progress of each file and the current transfer speed. Sendrift uses a direct connection when possible. The relay forwards files without saving a copy. |
| Check progress outside the app | Follow transfers through Android notifications or iOS Live Activities. On macOS, reopen Sendrift from the menu bar or Dock. |
| Find past transfers | Search or filter the transfer history on your device. You can copy a note, reopen a link, or clear the list. |
| Use the controls that work for you | Sendrift has light and dark themes, reduced-motion support, and accessible controls for keyboards and screen readers. |

## Supported platforms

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
