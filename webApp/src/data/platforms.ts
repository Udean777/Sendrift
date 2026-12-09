import type { FaqEntry } from '../lib/seo';

export type PlatformId = 'web' | 'android' | 'macos' | 'windows' | 'linux' | 'ios';

export interface PlatformCommand {
  label: string;
  command: string;
}

export interface PlatformEntry {
  id: PlatformId;
  name: string;
  badge: string;
  summary: string;
  requirements: string;
  primaryAction: {
    label: string;
    href: string;
    external: boolean;
  };
  commands: PlatformCommand[];
  notes: string[];
}

export const PLATFORMS: PlatformEntry[] = [
  {
    id: 'web',
    name: 'Web',
    badge: 'No install · WebRTC P2P',
    summary:
      'Transfer files, notes, and links directly between browsers using encrypted WebRTC DataChannels with zero server-side file storage.',
    requirements: 'Modern Chromium, Firefox, or Safari browser',
    primaryAction: {
      label: 'Open Web App',
      href: '/app',
      external: false,
    },
    commands: [],
    notes: [
      'Auto-discovers peers on the same network or pairs across networks with a 6-character room code.',
      'Stores transfer history locally in IndexedDB.',
    ],
  },
  {
    id: 'android',
    name: 'Android',
    badge: 'APK · Direct LAN TCP',
    summary:
      'Native Jetpack Compose app using NsdManager discovery and high-speed chunked TCP streaming on your local Wi-Fi network.',
    requirements: 'Android 7.0 (API 24) or newer',
    primaryAction: {
      label: 'Download Sendrift-latest.apk',
      href: 'https://github.com/Udean777/Sendrift/releases/latest/download/Sendrift-latest.apk',
      external: true,
    },
    commands: [],
    notes: [
      'Allow Install unknown apps when installing the APK manually.',
      'Grant Nearby devices / Wi-Fi permissions so Sendrift can discover peers on your LAN.',
      'Signed .aab bundles are also published on GitHub Releases.',
    ],
  },
  {
    id: 'macos',
    name: 'macOS',
    badge: 'Apple Silicon arm64 · .dmg / Homebrew',
    summary:
      'Desktop app with Bonjour (_sendrift._tcp) local discovery, live throughput readout, and native macOS file pickers.',
    requirements: 'Apple Silicon (arm64) · macOS 13 Ventura or newer',
    primaryAction: {
      label: 'Download macOS .dmg',
      href: 'https://github.com/Udean777/Sendrift/releases',
      external: true,
    },
    commands: [
      {
        label: 'One-Line CLI Installer (verifies SHA-256 & clears quarantine)',
        command: 'curl -fsSL https://raw.githubusercontent.com/Udean777/Sendrift/main/scripts/install-macos.sh | bash',
      },
      {
        label: 'Homebrew Cask',
        command: 'brew tap Udean777/sendrift https://github.com/Udean777/Sendrift.git && brew install --cask Udean777/sendrift/sendrift-app',
      },
      {
        label: 'If Gatekeeper warns on manual .dmg install',
        command: 'xattr -cr /Applications/Sendrift.app',
      },
    ],
    notes: [
      'Allow Local Network access on first launch so nearby Sendrift devices can be discovered.',
    ],
  },
  {
    id: 'windows',
    name: 'Windows',
    badge: 'x64 · .exe Installer',
    summary:
      'Native desktop installer supporting in-place upgrades and fast local network transfers with two-way verification.',
    requirements: 'Windows 10 / 11 (x64)',
    primaryAction: {
      label: 'Download Windows .exe',
      href: 'https://github.com/Udean777/Sendrift/releases',
      external: true,
    },
    commands: [],
    notes: [
      'If Windows Defender SmartScreen appears, choose More info -> Run anyway.',
      'Click Allow on the Windows Firewall prompt for Private networks on first launch.',
    ],
  },
  {
    id: 'linux',
    name: 'Linux',
    badge: 'Debian / Ubuntu x64 · .deb',
    summary:
      'Desktop package with automatic dependency resolution, jMDNS discovery, and local SQLite transfer history.',
    requirements: 'Debian / Ubuntu x86_64',
    primaryAction: {
      label: 'Download Linux .deb',
      href: 'https://github.com/Udean777/Sendrift/releases',
      external: true,
    },
    commands: [
      {
        label: 'One-Line CLI Installer (verifies SHA-256 & installs via apt-get)',
        command: 'curl -fsSL https://raw.githubusercontent.com/Udean777/Sendrift/main/scripts/install-linux.sh | bash',
      },
      {
        label: 'Manual .deb install',
        command: 'sudo apt install ./Sendrift-v<version>-Linux-x64.deb',
      },
    ],
    notes: [
      'Ensure mDNS (UDP port 5353) and TCP port 53317 are allowed on your local network profile.',
    ],
  },
  {
    id: 'ios',
    name: 'iOS & iPadOS',
    badge: 'SwiftUI · Build from Source',
    summary:
      'Native SwiftUI client powered by Network.framework (NWBrowser, NWListener, NWConnection) and the shared KMP core.',
    requirements: 'macOS with Xcode 16+ · iOS 16+',
    primaryAction: {
      label: 'View iOS Source on GitHub',
      href: 'https://github.com/Udean777/Sendrift',
      external: true,
    },
    commands: [
      {
        label: 'Clone & open in Xcode',
        command: 'git clone https://github.com/Udean777/Sendrift.git && open Sendrift/iosApp/iosApp.xcodeproj',
      },
    ],
    notes: [
      'Prebuilt .ipa binaries are not published yet; build and sign with your Personal Team in Xcode.',
      'Received files are saved directly to Documents/Sendrift in the iOS Files app.',
    ],
  },
];

export const SHA256_COMMANDS: PlatformCommand[] = [
  {
    label: 'macOS',
    command: 'shasum -a 256 -c SHA256SUMS.txt --ignore-missing',
  },
  {
    label: 'Linux',
    command: 'sha256sum -c SHA256SUMS.txt --ignore-missing',
  },
  {
    label: 'Windows (PowerShell)',
    command: 'Get-FileHash .\\Sendrift-v<version>-Windows-x64.exe -Algorithm SHA256',
  },
];

export const LANDING_FAQS: FaqEntry[] = [
  {
    question: 'Does Sendrift upload my files to any cloud server?',
    answer:
      'No. Native apps transfer files directly over your local Wi-Fi TCP connection, and Sendrift Web transfers files directly browser-to-browser via encrypted WebRTC DataChannels. Servers never receive or store your file bytes.',
  },
  {
    question: 'How does the two-way 4-digit verification code work?',
    answer:
      'Before any bytes are sent, the sender confirms the transfer and receives a 4-digit verification code. The receiver sees the same 4-digit code along with the sender details and file summary, and must accept within 45 seconds before streaming begins.',
  },
  {
    question: 'What is the difference between Sendrift Web and the native apps?',
    answer:
      'Sendrift Web runs in any modern browser with zero installation using WebRTC DataChannels (auto-discovering peers on the same network or pairing via a 6-character room code). Native Android, iOS, macOS, Windows, and Linux apps use mDNS (_sendrift._tcp) and raw TCP sockets on port 53317 for direct LAN transfers.',
  },
  {
    question: 'Is there a file size limit or account requirement?',
    answer:
      'No account or sign-in is required. Native apps stream chunked files directly over local TCP, while Sendrift Web streams 16 KB–64 KB chunks over WebRTC with backpressure control so large files stay memory-safe.',
  },
];
