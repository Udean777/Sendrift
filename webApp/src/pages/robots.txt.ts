import type { APIRoute } from 'astro';
import { DEFAULT_SITE_URL } from '../lib/seo';

export function buildRobotsTxt(siteBase: string | URL = DEFAULT_SITE_URL): string {
  const sitemapUrl = new URL('sitemap-index.xml', siteBase).href;
  const llmsUrl = new URL('llms.txt', siteBase).href;
  return [
    'User-agent: *',
    'Allow: /',
    '',
    'User-agent: Googlebot',
    'Allow: /',
    '',
    'User-agent: OAI-SearchBot',
    'Allow: /',
    '',
    'User-agent: GPTBot',
    'Allow: /',
    '',
    'User-agent: PerplexityBot',
    'Allow: /',
    '',
    'User-agent: ClaudeBot',
    'Allow: /',
    '',
    `Sitemap: ${sitemapUrl}`,
    `# LLMs: ${llmsUrl}`,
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
