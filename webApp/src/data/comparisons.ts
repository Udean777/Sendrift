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
    title: 'Sendrift vs AirDrop — Cross-Platform Local File Transfer Comparison',
    metaDescription:
      'Compare Sendrift and Apple AirDrop for local file transfer. See how Sendrift bridges Android, Windows, Linux, macOS, and browsers without cloud storage.',
    headline: 'Sendrift vs AirDrop',
    lead: 'AirDrop is built into Apple hardware. Sendrift brings local Wi-Fi and browser file transfer to Android, Windows, Linux, macOS, and iPhone/iPad via Sendrift Web.',
    verdict:
      'Use AirDrop when both devices are Apple products nearby. Choose Sendrift when you need to transfer files between Android, Windows, Linux, macOS, or a browser without accounts or cloud uploads.',
    rows: [
      {
        feature: 'Supported platforms',
        sendrift: 'Android, macOS, Windows, Linux, and Web (recommended on iOS/iPadOS)',
        competitor: 'iOS, iPadOS, and macOS only',
      },
      {
        feature: 'Local Wi-Fi transfer',
        sendrift: 'Yes — mDNS discovery and direct TCP between native apps',
        competitor: 'Yes — Apple Wireless Direct Link (Wi-Fi + Bluetooth)',
      },
      {
        feature: 'Browser support (no install)',
        sendrift: 'Yes — Sendrift Web via encrypted WebRTC',
        competitor: 'No',
      },
      {
        feature: 'Cross-network transfer',
        sendrift: 'Yes — private invitations with end-to-end encrypted relay',
        competitor: 'No (nearby devices only)',
      },
      {
        feature: 'Transfer verification',
        sendrift: '4-digit verification code on both screens (45s approval window)',
        competitor: 'Device name & Apple ID contact prompt',
      },
      {
        feature: 'Open source',
        sendrift: 'Yes (Kotlin Multiplatform + Astro/React)',
        competitor: 'Proprietary',
      },
    ],
    bestForSendrift: [
      'Sending photos or documents between Android, Windows, Linux, and macOS.',
      'Transferring files to someone on a different network using a private invitation.',
      'Sharing quickly from a browser without installing an app on iPhone or iPad.',
    ],
    bestForCompetitor: [
      'Instant transfers exclusively between iPhone, iPad, and Mac.',
      'Sending files when Wi-Fi router access is unavailable and both devices are Apple.',
    ],
    faqs: [
      {
        question: 'Can Sendrift replace AirDrop between Android and Mac or Windows?',
        answer:
          'Yes. Sendrift discovers native apps on the same Wi-Fi network over mDNS and streams files directly over TCP without cloud storage.',
      },
      {
        question: 'How does Sendrift work on iPhone and iPad compared to AirDrop?',
        answer:
          'The native iOS and iPadOS app is not yet stable, so we recommend opening Sendrift Web in Safari or another browser to send and receive files with Android, Windows, Linux, or macOS.',
      },
    ],
  },
  {
    slug: 'sendrift-vs-localsend',
    competitorName: 'LocalSend',
    title: 'Sendrift vs LocalSend — Local & Browser File Transfer Compared',
    metaDescription:
      'Compare Sendrift and LocalSend for open-source local file transfer. See differences in browser WebRTC support, cross-network invitations, and verification.',
    headline: 'Sendrift vs LocalSend',
    lead: 'Both Sendrift and LocalSend are free, open-source, and avoid cloud file storage. The main difference is browser access and cross-network invitations.',
    verdict:
      'Both tools excel on local Wi-Fi. Sendrift is ideal when one device only has a browser, when you want a 4-digit verification code on every transfer, or when devices sit on different networks.',
    rows: [
      {
        feature: 'Local Wi-Fi transfer',
        sendrift: 'Yes — mDNS (_sendrift._tcp) + direct TCP, no size limit',
        competitor: 'Yes — multicast/HTTP over local network, no size limit',
      },
      {
        feature: 'Browser web app (no install)',
        sendrift: 'Yes — Sendrift Web (/app) over WebRTC',
        competitor: 'No standalone browser-to-browser web app',
      },
      {
        feature: 'Cross-network transfer',
        sendrift: 'Yes — expiring private invitation with E2EE relay (up to 64 MiB)',
        competitor: 'Local network only',
      },
      {
        feature: 'Verification step',
        sendrift: 'Matching 4-digit code shown on sender and receiver',
        competitor: 'Accept/decline prompt (optional PIN in settings)',
      },
      {
        feature: 'iOS & iPadOS status',
        sendrift: 'Sendrift Web recommended (native iOS app not yet stable)',
        competitor: 'Native iOS/iPadOS app available',
      },
      {
        feature: 'Core technology',
        sendrift: 'Kotlin Multiplatform + Compose Multiplatform + WebRTC',
        competitor: 'Flutter / Dart',
      },
    ],
    bestForSendrift: [
      'Transferring files when one device cannot install apps (work laptops, shared PCs, or iOS via browser).',
      'Pairing devices across different networks using a private invitation link or QR code.',
      'Confirming every transfer with a 4-digit code before data streams.',
    ],
    bestForCompetitor: [
      'Users who want a native iOS/iPadOS App Store build right now.',
      'Purely offline LAN transfers where no browser or signaling server is ever needed.',
    ],
    faqs: [
      {
        question: 'Does Sendrift work without internet like LocalSend?',
        answer:
          'Yes. When both devices run the Sendrift native app on Android, macOS, Windows, or Linux on the same Wi-Fi or Ethernet network, they discover each other via mDNS and transfer over TCP with no internet required.',
      },
      {
        question: 'Why does Sendrift offer a web app too?',
        answer:
          'Sendrift Web lets you send or receive files from any modern browser without installing software, which is especially useful on restricted work computers or iPhone and iPad.',
      },
    ],
  },
  {
    slug: 'sendrift-vs-snapdrop',
    competitorName: 'Snapdrop & PairDrop',
    title: 'Sendrift vs Snapdrop & PairDrop — Native Speed Meets Browser P2P',
    metaDescription:
      'Compare Sendrift with Snapdrop and PairDrop. Learn when browser-only WebRTC shines and when Sendrift native TCP apps deliver faster local transfers.',
    headline: 'Sendrift vs Snapdrop & PairDrop',
    lead: 'Snapdrop and PairDrop popularized instant WebRTC transfers in the browser. Sendrift pairs that browser convenience with native Kotlin Multiplatform apps for local TCP speed.',
    verdict:
      'Choose Snapdrop or PairDrop if you only ever want a browser tab. Choose Sendrift if you want native desktop and Android apps with direct LAN TCP transfers alongside a WebRTC browser app.',
    rows: [
      {
        feature: 'Browser-to-browser transfer',
        sendrift: 'Yes — encrypted WebRTC data channels',
        competitor: 'Yes — WebRTC data channels',
      },
      {
        feature: 'Native desktop & Android apps',
        sendrift: 'Yes — Android, macOS, Windows, Linux (direct mDNS + TCP)',
        competitor: 'PWA / browser-based (PairDrop has Android wrapper)',
      },
      {
        feature: 'LAN transfer without browser limits',
        sendrift: 'Yes — native apps stream over TCP with no browser memory overhead',
        competitor: 'Subject to browser tab memory and WebRTC limits',
      },
      {
        feature: 'Cross-network pairing',
        sendrift: 'Expiring single-use private invitations (E2EE relay)',
        competitor: 'PairDrop supports room pairing codes; Snapdrop is LAN-focused',
      },
      {
        feature: 'Verification step',
        sendrift: 'Matching 4-digit code on both screens before acceptance',
        competitor: 'Accept/decline prompt by device alias',
      },
      {
        feature: 'Cloud file storage',
        sendrift: 'None — direct P2P or zero-storage relay',
        competitor: 'None — WebRTC peer-to-peer',
      },
    ],
    bestForSendrift: [
      'Large local transfers between Android, macOS, Windows, or Linux using native TCP instead of browser memory.',
      'Mixed workflows where one side uses a native app and the other uses a browser.',
      'Verifying the exact recipient with a 4-digit code on both screens.',
    ],
    bestForCompetitor: [
      'Quick one-off browser-to-browser transfers on the same Wi-Fi without installing anything.',
    ],
    faqs: [
      {
        question: 'Can Sendrift transfer between a browser and a native app?',
        answer:
          'Yes. Sendrift Web can connect with native Sendrift apps via a zero-storage WebSocket relay (up to 64 MiB and 2,048 frames per room), while two native apps on the same Wi-Fi transfer directly over TCP with no size limit.',
      },
    ],
  },
];

export function getComparisonBySlug(slug: string): ComparisonEntry | undefined {
  return COMPARISONS.find((entry) => entry.slug === slug);
}
