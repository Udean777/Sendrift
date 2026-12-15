# Sendrift Installation Guide

Install Sendrift on Android, macOS, Windows, or Linux, or use it in your browser.

The native app for iOS and iPadOS is not yet stable. We recommend using [Sendrift Web](https://sendrift.pages.dev/app) on iPhone and iPad.

All release binaries are published on [GitHub Releases](https://github.com/Udean777/Sendrift/releases).

---

## Web

Open [Sendrift Web](https://sendrift.pages.dev/app) in Chromium, Firefox, or Safari. You can send and receive files without installing an app.

1. Open **`/app`** on your hosted Sendrift Web instance (for example, your Cloudflare Pages deployment).
2. Sendrift can find devices automatically through the discovery service. Across networks, open connection settings and select **Create private invitation** when available. Share the invitation link or code, or have the other device scan its QR code. The unused invitation expires after 10 minutes. Deployments with legacy rooms enabled also accept a **6-character room code** or a `/app?room=XXXXXX` link.
3. If a link leads to **Page not found**, choose **Open Sendrift Web**. If Sendrift stops unexpectedly, choose **Reload workspace**.
4. Follow the [deployment guide](WEB_DEPLOYMENT.md) to host your own instance.

### Install Sendrift Web as an App (PWA)

You can install Sendrift Web on your phone or computer to open it in a standalone window without browser bars:

- **Android (Chrome / Edge):**
  1. Open [Sendrift Web](https://sendrift.pages.dev/app) (or **`/download`**) and tap **Install app** (or **Install Web App (PWA)**).
  2. Tap **Install** → **Add to home screen** to launch Sendrift in its own window and appear in the Android Share Sheet without sideloading an APK.
  - Video walkthrough: [install-android-pwa.mp4](assets/install-android-pwa.mp4)
- **Desktop (Chrome / Edge):** Open **`/download`** or **`/app`** and click **Install Web App** (or use the browser menu → **Install app**).
- **iPhone & iPad (Safari):**
  1. Open [Sendrift Web](https://sendrift.pages.dev/app) in Safari and tap **Share** (on iPhone, open the `=` page menu first if needed).
  2. Tap **Add to Home Screen** (under **View More** if needed), keep **Open as Web App** enabled, and tap **Add**.
  - Video walkthrough: [install-iphone-pwa.mp4](assets/install-iphone-pwa.mp4)
- **macOS (Safari, Sonoma 14+):**
  1. Open [Sendrift Web](https://sendrift.pages.dev/app) in Safari.
  2. Choose **File → Add to Dock**, then click **Add**.
  - Video walkthrough: [install-macos-pwa.mp4](assets/install-macos-pwa.mp4)

---

## Android

1. Download **`Sendrift-latest.apk`** (or **`Sendrift-v<version>-<code>.apk`**) from [GitHub Releases](https://github.com/Udean777/Sendrift/releases).
2. Open the downloaded `.apk` file on your Android device.
3. If prompted, allow your browser or file manager to **Install unknown apps**, then tap **Install**.
4. Open Sendrift and connect both devices to the same Wi-Fi for automatic discovery. If discovery is paused, tap **Resume discovery**. If discovery reports a network problem, check Wi-Fi and tap **Try again** when offered.
5. Allow notifications if you want Android to show incoming offers and transfer progress outside the app.

*(The signed `.aab` artifact is also published for Google Play Console distribution.)*

---

<a id="ios-build-from-source-via-xcode"></a>

## iOS and iPadOS

The native app for iOS and iPadOS is not yet stable. We recommend using [Sendrift Web](https://sendrift.pages.dev/app) on iPhone and iPad.

### Developer builds with Xcode

Prebuilt `.ipa` releases for iOS are not published yet. The app targets iOS 18.2 or later. To run Sendrift on an iOS Simulator or your own iPhone or iPad:

1. Clone this repository on macOS with Xcode 16.2 or later and the corresponding iOS SDK installed.
2. Open `iosApp/iosApp.xcodeproj` in Xcode.
3. Select the `iosApp` scheme and run on **iOS Simulator**, or choose your **Personal Team** under **Signing & Capabilities** to install directly to a connected device via USB.

---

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
   - **Terminal:** Run:
     ```bash
     xattr -cr /Applications/Sendrift.app
     ```
4. Open **Sendrift** from Applications. If macOS asks for **Local Network** access, allow it so Sendrift can discover nearby devices.

---

## Windows (`x64`)

1. Download **`Sendrift-v<version>-Windows-x64.exe`** from [GitHub Releases](https://github.com/Udean777/Sendrift/releases).
2. Double-click the `.exe` installer.
   - If **Windows Defender SmartScreen** appears (*"Windows protected your PC"*), click **More info** → **Run anyway**.
   - Run the same installer to update an existing copy of Sendrift.
3. When launching Sendrift for the first time, click **Allow** on the **Windows Firewall** prompt for **Private networks** so local network discovery and transfers work.

---

## Linux (Debian / Ubuntu `x86_64`)

### Option 1: One-Line CLI Installer (Recommended)

Downloads the latest `.deb`, verifies its SHA-256 checksum, and uses `apt-get` to install it and any dependencies:

```bash
curl -fsSL https://raw.githubusercontent.com/Udean777/Sendrift/main/scripts/install-linux.sh | bash
```

### Option 2: Manual `.deb`

Download **`Sendrift-v<version>-Linux-x64.deb`** from [GitHub Releases](https://github.com/Udean777/Sendrift/releases) and install using `apt`:

```bash
sudo apt install ./Sendrift-v<version>-Linux-x64.deb
```

---

## Verifying Downloads (`SHA256SUMS.txt`)

Each GitHub release includes a **`SHA256SUMS.txt`** file. Download both the installer and `SHA256SUMS.txt` into the same directory and verify:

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
  Compare the output hash with the corresponding entry in `SHA256SUMS.txt`.
