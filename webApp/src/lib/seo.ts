export const SITE_NAME = 'Sendrift';
export const DEFAULT_SITE_URL = 'https://sendrift.pages.dev';
export const DEFAULT_DESCRIPTION =
  'Fast, private file sharing across Android, macOS, Windows, Linux, and browsers. Send files, links, and notes directly between devices with no cloud storage.';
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
    operatingSystem: 'Web, Android, macOS, Windows, Linux, iOS and iPadOS (web recommended while the iPhone and iPad app is still in progress)',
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
      'Direct file, link, and note sharing on the same Wi-Fi network',
      '4-digit confirmation code shown on both devices before transfer',
      'Encrypted browser sharing and private invitations across different networks',
      'No account sign-up and no cloud file storage',
      'Transfer history saved only on your device',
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
    name: 'How to share files with Sendrift',
    description:
      'Find nearby devices on your Wi-Fi or in Sendrift Web, confirm the 4-digit code, and send files directly.',
    step: [
      {
        '@type': 'HowToStep',
        position: 1,
        name: 'Find the other device',
        text: 'Open Sendrift on both devices. Devices on the same Wi-Fi appear automatically, or you can connect across different networks with a private invitation.',
        url: resolveCanonicalUrl('/how-it-works#discovery', siteBase),
      },
      {
        '@type': 'HowToStep',
        position: 2,
        name: 'Compare the 4-digit code',
        text: 'Choose the files, links, or notes you want to send, then check that the 4-digit code matches on both screens before accepting within 45 seconds.',
        url: resolveCanonicalUrl('/how-it-works#confirmation', siteBase),
      },
      {
        '@type': 'HowToStep',
        position: 3,
        name: 'Follow the transfer',
        text: 'Files travel directly between devices whenever possible, or through a temporary encrypted connection that never saves a copy.',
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
