# Sendrift SEO & Off-Page Launch Playbook (Phase 4)

The on-page metadata, structured data (`Organization`, `WebSite`, `SoftwareApplication`, `HowTo`, `FAQPage`, `BreadcrumbList`), `llms.txt`, `robots.txt`, sitemap `<lastmod>`, and pillar/comparison pages are built into `webApp/`.

Complete the external infrastructure and off-page steps below to build domain authority and rank for competitive queries like **local file transfer** and **cross-platform file sharing**.

## 1. Active Domain (`https://sendrift.pages.dev`)

The current production domain is `https://sendrift.pages.dev`, which is already configured as the default in `webApp/src/lib/seo.ts`, `webApp/astro.config.mjs`, and `webApp/public/llms.txt`.

*(Optional for later)* If you migrate to a dedicated custom domain in the future:
1. Set `PUBLIC_SITE_URL=https://<your-domain>` in Cloudflare Pages build environment variables.
2. Update `DEFAULT_SITE_URL` in `webApp/src/lib/seo.ts` and the URLs in `webApp/public/llms.txt`.

## 2. Search Console & Fast Indexing

1. **Google Search Console:** Verify ownership of `https://sendrift.pages.dev` (HTML file verification via `webApp/public/google52769093ecddf5f1.html`), then submit `https://sendrift.pages.dev/sitemap-index.xml`.
2. **Bing Webmaster Tools & IndexNow:** Import from Google Search Console, verify `https://sendrift.pages.dev`, and submit `https://sendrift.pages.dev/sitemap-index.xml`. Bing feeds search results for ChatGPT/Copilot, so indexing here directly supports AI search visibility.
3. **Core Web Vitals:** Monitor the GSC Core Web Vitals report after real-user CrUX data accumulates (targets: LCP <= 2.5s, INP < 200ms, CLS < 0.1).

## 3. Off-Page Authority & AI Citation Signals

Search engines and AI answer engines rely on third-party consensus to rank software tools:

- **GitHub Repository:** Ensure repository description, website URL, and topics are set (`file-sharing`, `local-file-transfer`, `peer-to-peer`, `webrtc`, `kotlin-multiplatform`, `compose-multiplatform`).
- **AlternativeTo:** List Sendrift as an open-source alternative to AirDrop, LocalSend, Snapdrop, PairDrop, and WeTransfer, linking directly to the homepage and `/download`.
- **Product Hunt & Open-Source Directories:** Publish a launch listing highlighting Kotlin Multiplatform native LAN TCP + WebRTC browser transfers without cloud storage.
- **Community Discussions:** Share technical write-ups on Reddit (`r/selfhosted`, `r/androidapps`, `r/macapps`, `r/Kotlin`), Hacker News (Show HN), and Dev.to explaining the mDNS + 4-digit verification code + E2EE relay architecture.
