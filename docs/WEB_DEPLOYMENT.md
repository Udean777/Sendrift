# Sendrift Web Deployment Guide

This guide covers running **Sendrift Web** (`webApp/` + `webSignaling/`) locally and deploying it to **Cloudflare Pages** + **Cloudflare Workers (Durable Objects)** using **Bun**.

---

## Architecture Summary

- **`webApp/`**: Astro 5 + Tailwind CSS v4 static site (`/`, `/download`, `/how-it-works`, `/privacy`) with a React 19 island strictly isolated to `/app`.
- **`webSignaling/`**: Cloudflare Worker + Durable Object (`SignalingRoom` with WebSocket Hibernation API) providing:
  - **Auto LAN Discovery**: Daily-salted SHA-256 hash of `CF-Connecting-IP` (raw IPs are never stored or exposed).
  - **Room Code Pairing**: 6-character room codes (`?room=XXXXXX`) for cross-network browser pairing.
  - **Zero File Relay**: All transferred files and text stream directly browser-to-browser via encrypted WebRTC DataChannels.

---

## 1. Local Full-Stack Development

Prerequisites: **Bun 1.4.5+**

1. **Start the Signaling Server** (Terminal 1, port `8787`):
   ```bash
   cd webSignaling
   bun install
   bun run dev
   ```
   Verify health endpoint:
   ```bash
   curl http://localhost:8787/health
   ```

2. **Start the Web App** (Terminal 2, port `4321`):
   ```bash
   cd webApp
   bun install
   bun run dev
   ```
   Open `http://localhost:4321/app` in two browser windows (for example, a standard window and an Incognito window). By default, `/app` connects to `ws://localhost:8787/ws`.

---

## 2. Automated Deployment via GitHub Actions (Recommended)

The workflow [`.github/workflows/web-deploy.yml`](../.github/workflows/web-deploy.yml) deploys both **`webSignaling`** (Cloudflare Workers + Durable Objects) and **`webApp`** (Cloudflare Pages) automatically on every push to `main` touching `webApp/**` or `webSignaling/**`, or manually via **Actions -> Deploy Web & Signaling (Cloudflare) -> Run workflow**.

### Required GitHub Repository Secrets
Add these under **Settings -> Secrets and variables -> Actions -> Secrets**:

| Secret | How to obtain |
|---|---|
| `CLOUDFLARE_API_TOKEN` | Cloudflare Dashboard -> **My Profile -> API Tokens -> Create Token** with permissions: **Account -> Workers Scripts: Edit**, **Account -> Cloudflare Pages: Edit**, and **Account -> Account Settings: Read** |
| `CLOUDFLARE_ACCOUNT_ID` | Cloudflare Dashboard -> **Workers & Pages -> Overview** (right sidebar: **Account ID**) |

### Optional GitHub Repository Variables
Add these under **Settings -> Secrets and variables -> Actions -> Variables** (only needed if you customize project names, custom domains, or native Web relay):

| Variable | Default | Purpose |
|---|---|---|
| `CLOUDFLARE_PAGES_PROJECT` | `sendrift` | Cloudflare Pages project name (auto-created on first deploy) |
| `PUBLIC_SITE_URL` | `https://<project>.pages.dev` | Custom domain URL for canonical links, sitemap, and `robots.txt` |
| `PUBLIC_SIGNALING_URL` | Auto-detected from deployed Worker (`wss://.../ws`) | Override if using a custom Worker domain |
| `ALLOWED_ORIGINS` | Value in `webSignaling/wrangler.jsonc` | Comma-separated allowed origins when attaching a custom domain |
| `SENDRIFT_SIGNALING_URL` | *(empty — LAN only)* | Passed into [`.github/workflows/release.yml`](../.github/workflows/release.yml) so released Android, macOS, Windows, and Linux builds connect to Sendrift Web via your deployed Worker (`wss://<worker>/ws`) |

---

## 3. Manual CLI Deployment (Alternative)

### Deploy `webSignaling` to Cloudflare Workers

1. Authenticate Wrangler with your Cloudflare account:
   ```bash
   cd webSignaling
   bunx wrangler login
   ```
2. Deploy the Worker and Durable Object migration:
   ```bash
   bun run deploy
   ```
   Note the deployed URL (for example `https://sendrift-signaling.<your-subdomain>.workers.dev`).
3. Configure `ALLOWED_ORIGINS` in [`webSignaling/wrangler.jsonc`](../webSignaling/wrangler.jsonc) or via Cloudflare Dashboard variables if you attach a custom domain:
   ```text
   https://*.pages.dev,https://your-custom-domain.com,http://localhost:4321,http://127.0.0.1:4321
   ```
4. Verify the live health endpoint:
   ```bash
   curl https://sendrift-signaling.<your-subdomain>.workers.dev/health
   ```

---

## 3. Deploy `webApp` to Cloudflare Pages

Create a Cloudflare Pages project connected to this repository with the following build settings:

- **Framework preset:** `Astro` (or `None`)
- **Root directory:** `webApp`
- **Build command:** `bun run build`
- **Build output directory:** `dist`

Set these **Environment Variables** in Cloudflare Pages (**Settings → Environment variables**):

| Variable | Value | Notes |
|---|---|---|
| `BUN_VERSION` | `1.4.5` | Ensures Cloudflare Pages uses Bun `1.4.5` |
| `PUBLIC_SIGNALING_URL` | `wss://<your-worker-url>/ws` | WebSocket URL of your deployed `webSignaling` Worker |
| `PUBLIC_SITE_URL` | *(Optional)* `https://your-domain.com` | Only needed when using a custom domain; otherwise Cloudflare's automatic `CF_PAGES_URL` is used for canonical URLs, `sitemap-index.xml`, and `robots.txt` |

---

## 4. Post-Deploy Verification Checklist

1. Check `/robots.txt` and `/sitemap-index.xml` on your deployed Pages URL to confirm the domain matches your hosting URL.
2. Open `/app` on two devices or browsers and confirm WebRTC signaling connects (`Connected · Auto LAN` or `Connected · Room XXXXXX`) and completes a two-way 4-digit verified file transfer.
3. Run Chrome DevTools **Lighthouse** on `/` and `/download` to verify Performance, Accessibility, Best Practices, and SEO scores.
4. Run the local quality gate before pushing changes:
   ```bash
   cd webSignaling && bun run typecheck && bun run test
   cd ../webApp && bun run typecheck && bun run test && bun run build && bun run verify:seo
   ```
