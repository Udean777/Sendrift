import type { FaqEntry } from '../lib/seo';

export interface ComparisonRow {
  feature: string;
  sendrift: string;
  competitor: string;
}

export interface ComparisonEntry {
  slug: string;
  competitorName: string;
  title: string;
  metaDescription: string;
  headline: string;
  lead: string;
  verdict: string;
  rows: ComparisonRow[];
  bestForSendrift: string[];
  bestForCompetitor: string[];
  faqs: FaqEntry[];
}

export const COMPARISONS: ComparisonEntry[] = [
  {
    slug: 'sendrift-vs-airdrop',
    competitorName: 'AirDrop',
    title: 'Sendrift vs AirDrop | File Sharing Across Devices',
    metaDescription:
      'Compare Sendrift and Apple AirDrop for sending files nearby. See how Sendrift connects Android, Windows, Linux, macOS, and browsers without cloud storage.',
    headline: 'Sendrift vs AirDrop',
    lead: 'AirDrop is built into Apple devices. Sendrift lets you send files over Wi-Fi or from your browser across Android, Windows, Linux, macOS, and iPhone or iPad.',
    verdict:
      'Use AirDrop when both devices are Apple products nearby. Choose Sendrift when you need to send files between Android, Windows, Linux, macOS, or a browser without accounts or cloud uploads.',
    rows: [
      {
        feature: 'Supported devices',
        sendrift: 'Android, macOS, Windows, Linux, and browsers (recommended on iPhone and iPad)',
        competitor: 'iPhone, iPad, and Mac only',
      },
      {
        feature: 'Local Wi-Fi transfer',
        sendrift: 'Yes: automatic discovery and direct transfer between installed apps',
        competitor: 'Yes: built-in direct wireless transfer between Apple devices',
      },
      {
        feature: 'Use in a browser (no install)',
        sendrift: 'Yes: open Sendrift Web in your browser',
        competitor: 'No',
      },
      {
        feature: 'Across different networks',
        sendrift: 'Yes: one-time private invitations with end-to-end encryption',
        competitor: 'No (nearby devices only)',
      },
      {
        feature: 'Confirmation step',
        sendrift: '4-digit code shown on both screens (45s to accept)',
        competitor: 'Device name and contact prompt',
      },
      {
        feature: 'Open source',
        sendrift: 'Yes',
        competitor: 'No',
      },
    ],
    bestForSendrift: [
      'Sending photos or documents between Android, Windows, Linux, and macOS.',
      'Sharing files with someone on a different network using a private invitation.',
      'Sending quickly from a browser without installing an app on iPhone or iPad.',
    ],
    bestForCompetitor: [
      'Quick transfers exclusively between iPhone, iPad, and Mac.',
      'Sending files between Apple devices when no Wi-Fi router is available.',
    ],
    faqs: [
      {
        question: 'Can Sendrift replace AirDrop between Android and Mac or Windows?',
        answer:
          'Yes. Installed Sendrift apps find each other automatically on the same Wi-Fi and send files directly with no cloud storage.',
      },
      {
        question: 'How does Sendrift work on iPhone and iPad compared to AirDrop?',
        answer:
          'The iPhone and iPad app is still in progress, so we recommend opening Sendrift Web in Safari to send and receive files with Android, Windows, Linux, or macOS.',
      },
    ],
  },
  {
    slug: 'sendrift-vs-localsend',
    competitorName: 'LocalSend',
    title: 'Sendrift vs LocalSend | Wi-Fi & Browser File Sharing Compared',
    metaDescription:
      'Compare Sendrift and LocalSend for free, open-source file sharing. See differences in browser access, private invitations across networks, and confirmation codes.',
    headline: 'Sendrift vs LocalSend',
    lead: 'Both Sendrift and LocalSend are free, open source, and avoid cloud file storage. The main difference is browser access and sharing across different networks.',
    verdict:
      'Both tools work well on home Wi-Fi. Choose Sendrift when one device only has a browser, when you want a 4-digit code on every transfer, or when devices are on different networks.',
    rows: [
      {
        feature: 'Local Wi-Fi transfer',
        sendrift: 'Yes: automatic discovery and direct transfer, no size limit',
        competitor: 'Yes: direct local network transfer, no size limit',
      },
      {
        feature: 'Browser app (no install)',
        sendrift: 'Yes: Sendrift Web runs right in your browser',
        competitor: 'No standalone browser-to-browser app',
      },
      {
        feature: 'Across different networks',
        sendrift: 'Yes: expiring private invitation (up to 64 MB per session)',
        competitor: 'Same local network only',
      },
      {
        feature: 'Confirmation step',
        sendrift: 'Matching 4-digit code shown on both screens',
        competitor: 'Accept or decline prompt (optional PIN in settings)',
      },
      {
        feature: 'iPhone & iPad status',
        sendrift: 'Use Sendrift Web for now (iPhone and iPad app still in progress)',
        competitor: 'App Store app available',
      },
      {
        feature: 'Account or cloud required',
        sendrift: 'No',
        competitor: 'No',
      },
    ],
    bestForSendrift: [
      'Sending files when one device cannot install apps (work laptops, shared PCs, or iPhone and iPad via browser).',
      'Connecting devices on different networks using a private invitation link or QR code.',
      'Checking a matching 4-digit code before any file is sent.',
    ],
    bestForCompetitor: [
      'People who want an iPhone or iPad App Store app right now.',
      'Offline-only home network transfers where browser access is not needed.',
    ],
    faqs: [
      {
        question: 'Does Sendrift work without internet like LocalSend?',
        answer:
          'Yes. When both devices use the installed Sendrift app on Android, macOS, Windows, or Linux on the same Wi-Fi or wired network, they find each other automatically and transfer files with no internet required.',
      },
      {
        question: 'Why does Sendrift offer a web app too?',
        answer:
          'Sendrift Web lets you send or receive files from any modern browser without installing anything, which helps on restricted work computers or on iPhone and iPad.',
      },
    ],
  },
  {
    slug: 'sendrift-vs-snapdrop',
    competitorName: 'Snapdrop & PairDrop',
    title: 'Sendrift vs Snapdrop & PairDrop | Installed Apps & Browser Sharing',
    metaDescription:
      'Compare Sendrift with Snapdrop and PairDrop. See when browser-only sharing fits and when installed Sendrift apps handle large Wi-Fi transfers better.',
    headline: 'Sendrift vs Snapdrop & PairDrop',
    lead: 'Snapdrop and PairDrop made quick browser transfers popular. Sendrift pairs that browser convenience with installed apps for faster, unlimited local Wi-Fi transfers.',
    verdict:
      'Choose Snapdrop or PairDrop if you only ever want a browser tab. Choose Sendrift if you also want installed phone and computer apps for large Wi-Fi transfers with no size limit.',
    rows: [
      {
        feature: 'Browser-to-browser transfer',
        sendrift: 'Yes: direct encrypted browser transfer',
        competitor: 'Yes: direct browser transfer',
      },
      {
        feature: 'Desktop & Android apps',
        sendrift: 'Yes: Android, macOS, Windows, and Linux',
        competitor: 'Browser-based (PairDrop offers an Android wrapper)',
      },
      {
        feature: 'Large local Wi-Fi transfers',
        sendrift: 'Yes: installed apps transfer directly with no size limit',
        competitor: 'Limited by browser tab memory',
      },
      {
        feature: 'Across different networks',
        sendrift: 'One-time private invitations with end-to-end encryption',
        competitor: 'PairDrop supports room pairing; Snapdrop focuses on local Wi-Fi',
      },
      {
        feature: 'Confirmation step',
        sendrift: 'Matching 4-digit code on both screens before accepting',
        competitor: 'Accept or decline prompt by device name',
      },
      {
        feature: 'Cloud file storage',
        sendrift: 'None: files go directly or through a no-storage connection',
        competitor: 'None: direct browser transfer',
      },
    ],
    bestForSendrift: [
      'Large local transfers between Android, macOS, Windows, or Linux without browser limits.',
      'Mixed setups where one device uses the installed app and the other uses a browser.',
      'Confirming the right recipient with a 4-digit code on both screens.',
    ],
    bestForCompetitor: [
      'Quick one-off transfers between two browser tabs on the same Wi-Fi.',
    ],
    faqs: [
      {
        question: 'Can Sendrift transfer between a browser and an installed app?',
        answer:
          'Yes. Sendrift Web can send files to and from installed Sendrift apps (up to 64 MB per session, without storing a copy). Two installed apps on the same Wi-Fi transfer directly with no size limit.',
      },
    ],
  },
];

export function getComparisonBySlug(slug: string): ComparisonEntry | undefined {
  return COMPARISONS.find((entry) => entry.slug === slug);
}
