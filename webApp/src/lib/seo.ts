export const SITE_NAME = 'Sendrift';
export const DEFAULT_SITE_URL = 'https://sendrift.pages.dev';
export const DEFAULT_DESCRIPTION =
  'Fast, private local file transfer across Android, macOS, Windows, Linux, and browsers. Share files, links, and notes peer-to-peer with no cloud storage.';
export const GITHUB_REPO_URL = 'https://github.com/Udean777/Sendrift';
export const GITHUB_RELEASES_URL = 'https://github.com/Udean777/Sendrift/releases';

export interface BreadcrumbItem {
  name: string;
  path: string;
}

export interface FaqEntry {
  question: string;
  answer: string;
}

/**
 * Resolves an absolute canonical URL against the configured hosting site base,
 * normalizing trailing slashes consistently (keeping `/` for the root path).
 */
export function resolveCanonicalUrl(pathname: string, siteBase: string | URL = DEFAULT_SITE_URL): string {
  const base = new URL(siteBase.toString());
  const cleanedPath = pathname.trim() || '/';
  const withLeadingSlash = cleanedPath.startsWith('/') ? cleanedPath : `/${cleanedPath}`;
  const normalizedPath =
    withLeadingSlash.length > 1 && withLeadingSlash.endsWith('/')
      ? withLeadingSlash.slice(0, -1)
      : withLeadingSlash;
  return new URL(normalizedPath, base.origin).href;
}

export function buildSoftwareApplicationJsonLd(siteBase: string | URL = DEFAULT_SITE_URL): Record<string, unknown> {
  const canonicalHome = resolveCanonicalUrl('/', siteBase);
  const ogImageUrl = resolveCanonicalUrl('/og-image.jpg', siteBase);
  return {
    '@context': 'https://schema.org',
    '@type': 'SoftwareApplication',
    name: SITE_NAME,
    applicationCategory: 'UtilitiesApplication',
    applicationSubCategory: 'File Transfer',
    operatingSystem: 'Web, Android, macOS, Windows, Linux, iOS and iPadOS (web recommended, native app not yet stable)',
    url: canonicalHome,
    downloadUrl: resolveCanonicalUrl('/download', siteBase),
    softwareHelp: resolveCanonicalUrl('/how-it-works', siteBase),
    sameAs: GITHUB_REPO_URL,
    isAccessibleForFree: true,
    image: ogImageUrl,
    screenshot: ogImageUrl,
    description: DEFAULT_DESCRIPTION,
    offers: {
      '@type': 'Offer',
      price: '0',
      priceCurrency: 'USD',
    },
    featureList: [
      'Local Wi-Fi and peer-to-peer file, link, and note transfer',
      'Transfer approval with a matching 4-digit verification code',
      'End-to-end encrypted browser WebRTC and private relay invitations',
      'Transfers without server-side file storage or account sign-up',
      'On-device transfer history',
    ],
  };
}

export function buildOrganizationJsonLd(siteBase: string | URL = DEFAULT_SITE_URL): Record<string, unknown> {
  return {
    '@context': 'https://schema.org',
    '@type': 'Organization',
    name: SITE_NAME,
    url: resolveCanonicalUrl('/', siteBase),
    logo: resolveCanonicalUrl('/icon-512.png', siteBase),
    sameAs: [GITHUB_REPO_URL],
  };
}

export function buildWebSiteJsonLd(siteBase: string | URL = DEFAULT_SITE_URL): Record<string, unknown> {
  return {
    '@context': 'https://schema.org',
    '@type': 'WebSite',
    name: SITE_NAME,
    url: resolveCanonicalUrl('/', siteBase),
    description: DEFAULT_DESCRIPTION,
  };
}

export function buildHowToJsonLd(siteBase: string | URL = DEFAULT_SITE_URL): Record<string, unknown> {
  return {
    '@context': 'https://schema.org',
    '@type': 'HowTo',
    name: 'How to transfer files locally with Sendrift',
    description:
      'Discover nearby devices on local Wi-Fi or via Sendrift Web, confirm the 4-digit verification code, and stream files peer-to-peer.',
    step: [
      {
        '@type': 'HowToStep',
        position: 1,
        name: 'Find the other device',
        text: 'Open Sendrift on both devices. Native apps discover peers on the same Wi-Fi or Ethernet via mDNS, while Sendrift Web pairs devices on the same network or via a private invitation.',
        url: resolveCanonicalUrl('/how-it-works#discovery', siteBase),
      },
      {
        '@type': 'HowToStep',
        position: 2,
        name: 'Compare the 4-digit code',
        text: 'Select files, links, or notes to send and compare the 4-digit verification code shown on both screens before accepting within 45 seconds.',
        url: resolveCanonicalUrl('/how-it-works#confirmation', siteBase),
      },
      {
        '@type': 'HowToStep',
        position: 3,
        name: 'Follow the transfer',
        text: 'Files stream directly over local TCP or encrypted WebRTC, or through a zero-storage relay when devices are on restricted networks.',
        url: resolveCanonicalUrl('/how-it-works#streaming', siteBase),
      },
    ],
  };
}

export function buildBreadcrumbListJsonLd(
  items: BreadcrumbItem[],
  siteBase: string | URL = DEFAULT_SITE_URL,
): Record<string, unknown> {
  return {
    '@context': 'https://schema.org',
    '@type': 'BreadcrumbList',
    itemListElement: items.map((item, index) => ({
      '@type': 'ListItem',
      position: index + 1,
      name: item.name,
      item: resolveCanonicalUrl(item.path, siteBase),
    })),
  };
}

export function buildFaqPageJsonLd(entries: FaqEntry[]): Record<string, unknown> {
  return {
    '@context': 'https://schema.org',
    '@type': 'FAQPage',
    mainEntity: entries.map((entry) => ({
      '@type': 'Question',
      name: entry.question,
      acceptedAnswer: {
        '@type': 'Answer',
        text: entry.answer,
      },
    })),
  };
}
