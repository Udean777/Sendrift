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
    badge: 'Runs in your browser',
    summary:
      'Send files, notes, and links from your browser without installing an app.',
    requirements: 'Chromium, Firefox, or Safari',
    primaryAction: {
      label: 'Open Sendrift Web',
      href: '/app',
      external: false,
    },
    commands: [],
    notes: [
      'Find devices on the same network or share a private invitation across networks.',
      'Your transfer history stays in this browser.',
    ],
  },
  {
    id: 'android',
    name: 'Android',
    badge: 'APK installer',
    summary:
      'Send from the Android share menu or open Sendrift to find devices on your Wi-Fi.',
    requirements: 'Android 7.0 (API 24) or newer',
    primaryAction: {
      label: 'Download Sendrift-latest.apk',
      href: 'https://github.com/Udean777/Sendrift/releases/latest/download/Sendrift-latest.apk',
      external: true,
    },
    commands: [],
    notes: [
      'If Android asks, allow your browser or file manager to install the APK.',
      'Allow Nearby devices or Wi-Fi access when Sendrift asks so it can find other devices.',
      'GitHub Releases also has signed Android App Bundles (.aab).',
    ],
  },
  {
    id: 'macos',
    name: 'macOS',
    badge: 'Apple Silicon arm64 · .dmg / Homebrew',
    summary:
      'Drag files into Sendrift to share them with a device on your network.',
    requirements: 'Apple Silicon (arm64) · macOS 13 Ventura or newer',
    primaryAction: {
      label: 'Find the macOS DMG on GitHub',
      href: 'https://github.com/Udean777/Sendrift/releases',
      external: true,
    },
    commands: [
      {
        label: 'Install from Terminal (checks SHA-256 and clears quarantine)',
        command: 'curl -fsSL https://raw.githubusercontent.com/Udean777/Sendrift/main/scripts/install-macos.sh | bash',
      },
      {
        label: 'Install with Homebrew',
        command: 'brew tap Udean777/sendrift https://github.com/Udean777/Sendrift.git && brew install --cask Udean777/sendrift/sendrift-app',
      },
      {
        label: 'If macOS blocks the app after a manual install',
        command: 'xattr -cr /Applications/Sendrift.app',
      },
    ],
    notes: [
      'Allow Local Network access when macOS asks so Sendrift can find nearby devices.',
    ],
  },
  {
    id: 'windows',
    name: 'Windows',
    badge: 'x64 · EXE installer',
    summary:
      'Use the same installer for a first install or an update.',
    requirements: 'Windows 10 / 11 (x64)',
    primaryAction: {
      label: 'Find the Windows EXE on GitHub',
      href: 'https://github.com/Udean777/Sendrift/releases',
      external: true,
    },
    commands: [],
    notes: [
      'If Windows Defender SmartScreen appears, choose More info, then Run anyway.',
      'When Windows Firewall asks, allow access on private networks.',
    ],
  },
  {
    id: 'linux',
    name: 'Linux',
    badge: 'Debian / Ubuntu x64 · .deb',
    summary:
      'Install the Debian package with apt to pull in any dependencies.',
    requirements: 'Debian / Ubuntu x86_64',
    primaryAction: {
      label: 'Find the Linux DEB on GitHub',
      href: 'https://github.com/Udean777/Sendrift/releases',
      external: true,
    },
    commands: [
      {
        label: 'Install from Terminal (checks SHA-256 and runs apt-get)',
        command: 'curl -fsSL https://raw.githubusercontent.com/Udean777/Sendrift/main/scripts/install-linux.sh | bash',
      },
      {
        label: 'Install a downloaded DEB',
        command: 'sudo apt install ./Sendrift-v<version>-Linux-x64.deb',
      },
    ],
    notes: [
      'On your local network, allow mDNS on UDP port 5353 and transfers on TCP port 53317.',
    ],
  },
  {
    id: 'ios',
    name: 'iOS & iPadOS',
    badge: 'Native app not yet stable',
    summary: 'We recommend Sendrift Web on iPhone and iPad. Open it in your browser without installing an app.',
    requirements: 'Web version recommended',
    primaryAction: {
      label: 'Open Sendrift Web',
      href: '/app',
      external: false,
    },
    commands: [],
    notes: [],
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
    question: 'How do I use Sendrift on an iPhone or iPad?',
    answer:
      'The native app for iOS and iPadOS is not yet stable. We recommend opening Sendrift Web in your browser. No installation is required.',
  },
  {
    question: 'Does Sendrift store my files in the cloud?',
    answer:
      'Sendrift connects devices directly when it can. Some transfers go through a relay that forwards the files to the recipient without keeping a copy.',
  },
  {
    question: 'What is the 4-digit code for?',
    answer:
      'Compare the code on both screens to make sure you have the right device. The recipient can review the sender and items, then has 45 seconds to accept.',
  },
  {
    question: 'Can I send files without installing the app?',
    answer:
      'Yes. Open Sendrift Web in your browser. If the other device is on a different network, create a private invitation and share it with the other device. Legacy deployments may also support 6-character room codes.',
  },
  {
    question: 'Do I need an account?',
    answer:
      'You can send and receive files without signing up. Open Sendrift on both devices to start.',
  },
];
