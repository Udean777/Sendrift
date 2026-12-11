export const SITE_NAME = 'Sendrift';
export const DEFAULT_SITE_URL = 'https://sendrift.pages.dev';
export const DEFAULT_DESCRIPTION =
  'Send files, notes, and links between Android, iOS, macOS, Windows, Linux, and browsers. Check a 4-digit code before each transfer.';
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
    operatingSystem: 'Web, Android, iOS, macOS, Windows, Linux',
    url: canonicalHome,
    downloadUrl: resolveCanonicalUrl('/download', siteBase),
    image: ogImageUrl,
    screenshot: ogImageUrl,
    description: DEFAULT_DESCRIPTION,
    offers: {
      '@type': 'Offer',
      price: '0',
      priceCurrency: 'USD',
    },
    featureList: [
      'File and text transfer over a direct connection or relay',
      'Transfer approval with a matching 4-digit code',
      'Transfers without server-side file storage',
      'Transfer history on your device',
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
