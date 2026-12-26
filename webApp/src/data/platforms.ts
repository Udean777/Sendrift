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
      'Send files, notes, and links straight from your browser without installing anything.',
    requirements: 'Works in Chrome, Edge, Firefox, or Safari',
    primaryAction: {
      label: 'Open Sendrift Web',
      href: '/app',
      external: false,
    },
    commands: [],
    notes: [
      'Find devices on the same Wi-Fi, or share a private invitation to connect across different networks.',
      'Your transfer history stays only in this browser.',
    ],
  },
  {
    id: 'android',
    name: 'Android',
    badge: 'Direct download',
    summary:
      'Share from Android or open Sendrift to find nearby devices on your Wi-Fi.',
    requirements: 'Android 7.0 or newer',
    primaryAction: {
      label: 'Download for Android',
      href: 'https://github.com/Udean777/Sendrift/releases/latest/download/Sendrift-latest.apk',
      external: true,
    },
    commands: [],
    notes: [
      'If Android asks, allow your browser or file manager to install the downloaded app file.',
      'Allow Nearby devices or Wi-Fi access when asked so Sendrift can find other devices.',
    ],
  },
  {
    id: 'macos',
    name: 'macOS',
    badge: 'Apple Silicon Macs (M1 or newer)',
    summary:
      'Drag files into Sendrift to share them with a device on your Wi-Fi.',
    requirements: 'Mac with Apple chip (M1 or newer) · macOS 13 Ventura or newer',
    primaryAction: {
      label: 'Download for macOS',
      href: 'https://github.com/Udean777/Sendrift/releases',
      external: true,
    },
    commands: [
      {
        label: 'Install with one Terminal command',
        command: 'curl -fsSL https://raw.githubusercontent.com/Udean777/Sendrift/main/scripts/install-macos.sh | bash',
      },
      {
        label: 'Install with Homebrew',
        command: 'brew tap Udean777/sendrift https://github.com/Udean777/Sendrift.git && brew install --cask Udean777/sendrift/sendrift-app',
      },
      {
        label: 'If macOS blocks the app after downloading',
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
    badge: 'Windows installer',
    summary:
      'Download once to install Sendrift, or run the latest file again to update.',
    requirements: 'Windows 10 or Windows 11 (64-bit)',
    primaryAction: {
      label: 'Download for Windows',
      href: 'https://github.com/Udean777/Sendrift/releases',
      external: true,
    },
    commands: [],
    notes: [
      'If Windows SmartScreen appears, choose More info, then Run anyway.',
      'When Windows Firewall asks, allow access on your home or private Wi-Fi.',
    ],
  },
  {
    id: 'linux',
    name: 'Linux',
    badge: 'Debian & Ubuntu package',
    summary:
      'Download the installer package for Debian or Ubuntu.',
    requirements: 'Debian or Ubuntu (64-bit)',
    primaryAction: {
      label: 'Download for Linux',
      href: 'https://github.com/Udean777/Sendrift/releases',
      external: true,
    },
    commands: [
      {
        label: 'Install with one Terminal command',
        command: 'curl -fsSL https://raw.githubusercontent.com/Udean777/Sendrift/main/scripts/install-linux.sh | bash',
      },
      {
        label: 'Install a downloaded package file',
        command: 'sudo apt install ./Sendrift-v<version>-Linux-x64.deb',
      },
    ],
    notes: [
      'If your firewall blocks nearby devices, allow local network discovery and Sendrift transfers in your firewall settings.',
    ],
  },
  {
    id: 'ios',
    name: 'iOS & iPadOS',
    badge: 'Use in browser for now',
    summary: 'Use Sendrift Web in Safari on your iPhone or iPad. No download needed while the iPhone and iPad app is still in progress.',
    requirements: 'Works in Safari (no install needed)',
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
      'The iPhone and iPad app is still in progress, so we recommend opening Sendrift Web in Safari. You can also add it to your Home Screen like an app.',
  },
  {
    question: 'Does Sendrift store my files in the cloud?',
    answer:
      'No. Sendrift sends files directly between your devices whenever it can. When devices are on different networks, files pass through an encrypted connection that forwards them without keeping a copy.',
  },
  {
    question: 'What is the 4-digit code for?',
    answer:
      'Compare the code on both screens to make sure you are sending to the right device. The other person can review the files and has 45 seconds to accept.',
  },
  {
    question: 'Can I send files without installing the app?',
    answer:
      'Yes. Open Sendrift Web in your browser. If the other device is on a different network, create a private invitation link or QR code and share it.',
  },
  {
    question: 'Do I need an account?',
    answer:
      'No. You can send and receive files right away without signing up. Just open Sendrift on both devices.',
  },
];
