# Sendrift Installation Guide

> [← Back to README](../README.md) · [Development Setup](SETUP.md) · [Architecture](ARCHITECTURE.md) · [Web Deployment](WEB_DEPLOYMENT.md)

Install Sendrift as a native app on **Android, macOS, Windows, or Linux**, or install **Sendrift Web** as a standalone app (PWA) on **Android, iPhone, iPad, and macOS** without downloading an installer.

All native release binaries and `SHA256SUMS.txt` checksums are published on [GitHub Releases](https://github.com/Udean777/Sendrift/releases).

## Contents

- [Web](#web)
- [Install Sendrift Web as an App (PWA)](#install-sendrift-web-as-an-app-pwa)
- [Android](#android)
- [iOS and iPadOS](#ios-and-ipados)
- [macOS (Apple Silicon `arm64`, macOS 13+)](#macos-apple-silicon-arm64-macos-13)
- [Windows (`x64`)](#windows-x64)
- [Linux (Debian / Ubuntu `x86_64`)](#linux-debian--ubuntu-x86_64)
- [Verifying Downloads (`SHA256SUMS.txt`)](#verifying-downloads-sha256sums-txt)

---

## Web

Open **[Sendrift Web](https://sendrift.pages.dev/app)** in Chromium, Firefox, or Safari to send and receive files directly in your browser.

1. Open **`/app`** on the hosted instance (or your own deployment).
2. Sendrift discovers nearby devices on the same network automatically. To pair across networks, open connection settings and choose **Create private invitation**, then share the link, code, or QR code (unused invitations expire after 10 minutes). Deployments with legacy rooms enabled also accept 6-character room codes or `/app?room=XXXXXX`.
3. If a link leads to **Page not found**, choose **Open Sendrift Web**. If the workspace stops unexpectedly, choose **Reload workspace**.
4. See [Web Deployment](WEB_DEPLOYMENT.md) to self-host `webApp` and `webSignaling`.

---

## Install Sendrift Web as an App (PWA)

Install Sendrift Web to launch it in a standalone window without browser toolbars:

| Platform | Steps | Walkthrough |
| --- | --- | --- |
| **Android (Chrome / Edge)** | 1. Open [Sendrift Web](https://sendrift.pages.dev/app) (or `/download`) and tap **Install app**.<br>2. Tap **Install**, then **Add to home screen** if prompted. Open Sendrift from its new icon. | [install-android-pwa.mp4](../webApp/public/media/install-android-pwa.mp4) |
| **iPhone & iPad (Safari)** | 1. Open [Sendrift Web](https://sendrift.pages.dev/app) in Safari. Tap **Share**, or open **More (…)** to find it.<br>2. Tap **Add to Home Screen** (under **View More** if needed), keep **Open as Web App** on if offered, then tap **Add**. Open Sendrift from the Home Screen. | [install-iphone-pwa.mp4](../webApp/public/media/install-iphone-pwa.mp4) |
| **macOS (Safari, Sonoma 14+)** | 1. Open [Sendrift Web](https://sendrift.pages.dev/app) in Safari.<br>2. Choose **File → Add to Dock**, confirm the name, then click **Add**. Open Sendrift from the Dock. | [install-macos-pwa.mp4](../webApp/public/media/install-macos-pwa.mp4) |
| **Desktop (Chrome / Edge)** | Open `/download` or `/app` and click **Install Web App** (or use the browser menu → **Install app**). | — |

---

## Android

> Prefer not to sideload an APK? Use the [Android Web App (PWA)](#install-sendrift-web-as-an-app-pwa) above. Choose the native APK for pure offline LAN transfers and background transfer notifications.

1. Download **`Sendrift-latest.apk`** (or **`Sendrift-v<version>-<code>.apk`**) from [GitHub Releases](https://github.com/Udean777/Sendrift/releases).
2. Open the `.apk` file on your Android device.
3. If prompted, allow your browser or file manager to **Install unknown apps**, then tap **Install**.
4. Connect both devices to the same Wi-Fi for automatic discovery (tap **Resume discovery** if paused, or **Try again** if a network error appears).
5. Allow notifications so Android can show incoming offers and live transfer progress.

*(Signed `.aab` artifacts are also published on GitHub Releases for Google Play Console distribution.)*

---

<a id="ios-build-from-source-via-xcode"></a>

## iOS and iPadOS

The native app for iOS and iPadOS is not yet stable. We recommend using **[Sendrift Web](https://sendrift.pages.dev/app)** and adding it to your Home Screen ([PWA guide](#install-sendrift-web-as-an-app-pwa)).

### Developer builds with Xcode

Prebuilt `.ipa` releases are not published yet. The app targets iOS 18.2 or later:

1. Clone this repository on macOS with Xcode 16.2 or later and the corresponding iOS SDK installed.
2. Open `iosApp/iosApp.xcodeproj` in Xcode.
3. Select the `iosApp` scheme and run on **iOS Simulator**, or choose your **Personal Team** under **Signing & Capabilities** to install directly to a connected device via USB.

---

<a id="macos-apple-silicon-arm64-macos-13"></a>

## macOS (Apple Silicon `arm64`, macOS 13+)

### Option 1: One-Line CLI Installer (Recommended)

Downloads the latest DMG, verifies its SHA-256 checksum, installs `Sendrift.app` to `/Applications`, and clears Gatekeeper quarantine automatically:

```bash
curl -fsSL https://raw.githubusercontent.com/Udean777/Sendrift/main/scripts/install-macos.sh | bash
```

### Option 2: Homebrew Cask

```bash
brew tap Udean777/sendrift https://github.com/Udean777/Sendrift.git && brew install --cask Udean777/sendrift/sendrift-app
```

### Option 3: Manual `.dmg`

1. Download **`Sendrift-v<version>-macOS-arm64.dmg`** from [GitHub Releases](https://github.com/Udean777/Sendrift/releases).
2. Open the DMG and drag **`Sendrift.app`** into **`Applications`**.
3. If macOS Gatekeeper warns that Sendrift cannot be opened or is damaged:
   - **GUI:** Open **System Settings → Privacy & Security**, scroll down, and click **Open Anyway**.
   - **Terminal:**
     ```bash
     xattr -cr /Applications/Sendrift.app
     ```
4. Open **Sendrift** from Applications and allow **Local Network** access when prompted so Sendrift can discover nearby devices.

---

## Windows (`x64`)

1. Download **`Sendrift-v<version>-Windows-x64.exe`** from [GitHub Releases](https://github.com/Udean777/Sendrift/releases).
2. Double-click the `.exe` installer.
   - If **Windows Defender SmartScreen** appears (*"Windows protected your PC"*), click **More info** → **Run anyway**.
   - Run the same installer to update an existing copy of Sendrift.
3. On first launch, click **Allow** on the **Windows Firewall** prompt for **Private networks** so local discovery and transfers work.

---

<a id="linux-debian--ubuntu-x86_64"></a>

## Linux (Debian / Ubuntu `x86_64`)

### Option 1: One-Line CLI Installer (Recommended)

Downloads the latest `.deb`, verifies its SHA-256 checksum, and installs it with `apt-get`:

```bash
curl -fsSL https://raw.githubusercontent.com/Udean777/Sendrift/main/scripts/install-linux.sh | bash
```

### Option 2: Manual `.deb`

Download **`Sendrift-v<version>-Linux-x64.deb`** from [GitHub Releases](https://github.com/Udean777/Sendrift/releases) and install using `apt`:

```bash
sudo apt install ./Sendrift-v<version>-Linux-x64.deb
```

---

<a id="verifying-downloads-sha256sums-txt"></a>

## Verifying Downloads (`SHA256SUMS.txt`)

Each GitHub release includes a **`SHA256SUMS.txt`** file. Save both the installer and `SHA256SUMS.txt` in the same folder and verify:

- **macOS:**
  ```bash
  shasum -a 256 -c SHA256SUMS.txt --ignore-missing
  ```
- **Linux:**
  ```bash
  sha256sum -c SHA256SUMS.txt --ignore-missing
  ```
- **Windows (PowerShell):**
  ```powershell
  Get-FileHash .\Sendrift-v<version>-Windows-x64.exe -Algorithm SHA256
  ```
  Compare the output hash with the matching entry in `SHA256SUMS.txt`.
