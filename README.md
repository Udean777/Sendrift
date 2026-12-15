<div align="center">

<img src="webApp/public/apple-touch-icon.png" alt="Sendrift logo" width="96" height="96">

# Sendrift

**Send files, notes, and links between your phone, computer, and browser.**

Find nearby devices or connect across networks with a private invitation. No account required.

[![Latest release](https://img.shields.io/github/v/release/Udean777/Sendrift?style=flat-square&label=Latest%20release&logo=github)](https://github.com/Udean777/Sendrift/releases/latest)

[Install](#install) · [Screenshots](#screenshots) · [Features](#features) · [Documentation](#documentation)

</div>

---

## Screenshots

<p align="center">
  <img src="docs/assets/preview-desktop.gif" alt="Sendrift Web desktop preview (1280 × 800)" width="780">
  <br>
  <sub><strong>Desktop (1280 × 800)</strong> — Full workspace with nearby devices, send controls, and transfer panels</sub>
</p>

| Tablet (`768 × 1024`) | Mobile (`390 × 844`) |
| :---: | :---: |
| <img src="docs/assets/preview-tablet.gif" alt="Sendrift Web tablet preview (768 × 1024)" width="285"> | <img src="docs/assets/preview-mobile.gif" alt="Sendrift Web mobile preview (390 × 844)" width="176"> |
| Peer selection & quick send | Nearby devices & bottom nav |

## Install

| Platform | How to get Sendrift |
| --- | --- |
| Android | [Download the APK](https://github.com/Udean777/Sendrift/releases), install the [Web App (PWA)](docs/INSTALL.md#install-sendrift-web-as-an-app-pwa), or follow the [Android guide](docs/INSTALL.md#android). |
| iOS & iPadOS | **Native app not yet stable.** We recommend [Sendrift Web](https://sendrift.pages.dev/app) ([add to Home Screen](docs/INSTALL.md#install-sendrift-web-as-an-app-pwa)). [Developer build instructions](docs/INSTALL.md#ios-build-from-source-via-xcode). |
| macOS | [Install on Apple Silicon](docs/INSTALL.md#macos-apple-silicon-arm64-macos-13) with Homebrew, the installer script, a DMG, or [Safari Add to Dock](docs/INSTALL.md#install-sendrift-web-as-an-app-pwa). |
| Windows | [Install with the x64 EXE](docs/INSTALL.md#windows-x64). |
| Linux | [Install on Debian or Ubuntu](docs/INSTALL.md#linux-debian--ubuntu-x86_64) with the x64 DEB or installer script. |
| Web | [Use Sendrift in a modern browser](docs/INSTALL.md#web) or [install it as a PWA](docs/INSTALL.md#install-sendrift-web-as-an-app-pwa). |

## Send your first file

1. Open Sendrift on both devices. Pick a nearby device on the same network, or create a private invitation and share it with the other device.
2. Select the files you want to send. You can also send notes and links.
3. Compare the 4-digit verification code on both screens. The recipient has 45 seconds to accept.

## Features

### Connect and send

- **Nearby discovery.** Find devices on the same network, refresh the list, or pause discovery.
- **Private invitations.** Pair two devices across networks when the signaling server supports private relay. Invitations expire after 10 minutes. Deployments with legacy rooms enabled also accept 6-character room codes.
- **Flexible sharing.** Send several files together, drop them into the desktop or web app, or share from the Android share menu.
- **Direct transfers.** Sendrift connects devices directly when possible. If a relay is needed, it forwards files without keeping a copy. Private invitations provide end-to-end encryption for relayed contents.

### Track and revisit

- **Live progress.** See each file’s progress and transfer speed. Follow transfers through Android notifications or, in the experimental iOS and iPadOS app, Live Activities when enabled.
- **Local history.** Search and filter past transfers, copy a note, reopen a link, or clear the list.
- **Native controls.** Reopen Sendrift from the macOS menu bar or Dock. Use light or dark mode, reduced motion, keyboard controls, and screen readers.

## Documentation

- [Installation](docs/INSTALL.md) covers platform requirements, install steps, and SHA-256 verification.
- [Development setup](docs/SETUP.md) covers local builds, signing, and CI.
- [Architecture](docs/ARCHITECTURE.md) covers modules, transfer flows, and wire protocols.
- [Web deployment](docs/WEB_DEPLOYMENT.md) covers the web app and signaling service.
