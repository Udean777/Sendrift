import { describe, expect, it } from 'vitest';
import {
  buildBreadcrumbListJsonLd,
  buildFaqPageJsonLd,
  buildHowToJsonLd,
  buildOrganizationJsonLd,
  buildSoftwareApplicationJsonLd,
  buildWebSiteJsonLd,
  resolveCanonicalUrl,
} from '../src/lib/seo';
import { buildRobotsTxt } from '../src/pages/robots.txt';

describe('resolveCanonicalUrl', () => {
  it('resolves root path consistently', () => {
    expect(resolveCanonicalUrl('/', 'https://sendrift.pages.dev')).toBe('https://sendrift.pages.dev/');
    expect(resolveCanonicalUrl('', 'https://custom.example.com/')).toBe('https://custom.example.com/');
  });

  it('normalizes trailing slashes and missing leading slashes', () => {
    expect(resolveCanonicalUrl('/download/', 'https://sendrift.pages.dev')).toBe(
      'https://sendrift.pages.dev/download',
    );
    expect(resolveCanonicalUrl('how-it-works', 'https://custom.example.com')).toBe(
      'https://custom.example.com/how-it-works',
    );
  });
});

describe('JSON-LD builders', () => {
  it('builds SoftwareApplication schema', () => {
    const schema = buildSoftwareApplicationJsonLd('https://sendrift.pages.dev');
    expect(schema['@context']).toBe('https://schema.org');
    expect(schema['@type']).toBe('SoftwareApplication');
    expect(schema.name).toBe('Sendrift');
    expect(schema.url).toBe('https://sendrift.pages.dev/');
    expect(schema.downloadUrl).toBe('https://sendrift.pages.dev/download');
  });

  it('builds BreadcrumbList schema', () => {
    const schema = buildBreadcrumbListJsonLd(
      [
        { name: 'Home', path: '/' },
        { name: 'Download', path: '/download' },
      ],
      'https://sendrift.pages.dev',
    );
    expect(schema['@type']).toBe('BreadcrumbList');
    expect(schema.itemListElement).toEqual([
      {
        '@type': 'ListItem',
        position: 1,
        name: 'Home',
        item: 'https://sendrift.pages.dev/',
      },
      {
        '@type': 'ListItem',
        position: 2,
        name: 'Download',
        item: 'https://sendrift.pages.dev/download',
      },
    ]);
  });

  it('builds FAQPage schema', () => {
    const schema = buildFaqPageJsonLd([
      {
        question: 'Does Sendrift upload files to a server?',
        answer: 'No. Transfers run directly peer-to-peer between your devices.',
      },
    ]);
    expect(schema['@type']).toBe('FAQPage');
    expect(schema.mainEntity).toHaveLength(1);
  });

  it('builds Organization, WebSite, and HowTo schemas', () => {
    const org = buildOrganizationJsonLd('https://sendrift.pages.dev');
    expect(org['@type']).toBe('Organization');
    expect(org.sameAs).toContain('https://github.com/Udean777/Sendrift');

    const site = buildWebSiteJsonLd('https://sendrift.pages.dev');
    expect(site['@type']).toBe('WebSite');
    expect(site.url).toBe('https://sendrift.pages.dev/');

    const howTo = buildHowToJsonLd('https://sendrift.pages.dev');
    expect(howTo['@type']).toBe('HowTo');
    expect(howTo.step).toHaveLength(3);
  });
});

describe('buildRobotsTxt', () => {
  it('emits host-agnostic sitemap URL and AI crawler rules', () => {
    const txt = buildRobotsTxt('https://preview-test.pages.dev');
    expect(txt).toContain('User-agent: *');
    expect(txt).toContain('User-agent: OAI-SearchBot');
    expect(txt).toContain('User-agent: PerplexityBot');
    expect(txt).toContain('Allow: /');
    expect(txt).toContain('Sitemap: https://preview-test.pages.dev/sitemap-index.xml');
    expect(txt).toContain('https://preview-test.pages.dev/llms.txt');
  });
});
