import type { APIRoute } from 'astro';
import { DEFAULT_SITE_URL } from '../lib/seo';

export function buildRobotsTxt(siteBase: string | URL = DEFAULT_SITE_URL): string {
  const sitemapUrl = new URL('sitemap-index.xml', siteBase).href;
  return [
    'User-agent: *',
    'Allow: /',
    '',
    `Sitemap: ${sitemapUrl}`,
    '',
  ].join('\n');
}

export const GET: APIRoute = ({ site }) => {
  const baseUrl = site ?? new URL(DEFAULT_SITE_URL);
  return new Response(buildRobotsTxt(baseUrl), {
    headers: {
      'Content-Type': 'text/plain; charset=utf-8',
    },
  });
};
