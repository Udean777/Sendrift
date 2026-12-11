# Sendrift Web Deployment Guide

This guide covers running **Sendrift Web** (`webApp/` + `webSignaling/`) locally and deploying it to **Cloudflare Pages** + **Cloudflare Workers (Durable Objects)** using **Bun**.

---

## Architecture Summary

- **`webApp/`**: Astro 5 + Tailwind CSS v4 static site (`/`, `/download`, `/how-it-works`, `/privacy`) with a React 19 island strictly isolated to `/app`.
- **`webSignaling/`**: Cloudflare Worker + Durable Object (`SignalingRoom` with WebSocket Hibernation API) providing:
  - **Automatic discovery** uses a daily hash of the public IPv4 address or IPv6 /64 prefix from `CF-Connecting-IP` to find potential peers. Keep Cloudflare Pseudo IPv4 header overwriting disabled so the Worker receives the IPv6 address.
  - **Room codes** let browsers and native apps discover each other across networks. Codes contain six letters or digits.
  - **Transfer paths** include browser-to-browser WebRTC, native-to-native LAN TCP, and WebSocket relay through the Worker. The recipient approves the transfer before data is sent.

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
Add these under **Settings -> Secrets and variables -> Actions -> Variables** (one signaling URL variable is required for official native releases):

| Variable | Default | Purpose |
|---|---|---|
| `CLOUDFLARE_PAGES_PROJECT` | `sendrift` | Cloudflare Pages project name (auto-created on first deploy) |
| `PUBLIC_SITE_URL` | `https://<project>.pages.dev` | Custom domain URL for canonical links, sitemap, and `robots.txt` |
| `PUBLIC_SIGNALING_URL` | Auto-detected from deployed Worker (`wss://.../ws`) | Override if using a custom Worker domain |
| `ALLOWED_ORIGINS` | Value in `webSignaling/wrangler.jsonc` | Comma-separated allowed origins when attaching a custom domain |
| `SENDRIFT_SIGNALING_URL` | *(empty)* | Fallback for `PUBLIC_SIGNALING_URL`. Both workflows use the same precedence. The release workflow embeds the chosen `wss://<worker>/ws` URL into Android, iOS, macOS, Windows, and Linux builds. |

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

## 4. Discovery and transfer verification

After deploying Pages, request an unknown public URL. Verify HTTP 404, the Sendrift **Page not found** page, and its links to home and `/app`. Publish the generated `404.html` at the output root and preserve the 404 response when configuring redirects. The SEO check verifies that the page is static, marked `noindex`, and excluded from the sitemap. Check **Reload workspace** separately when testing a workspace render failure.

Deploy the Worker first and check its `/health` endpoint. On the same Wi-Fi, open Sendrift in a phone browser, laptop browser, and the official Android app. Confirm that each connection reaches **Connected** and opens the same automatic discovery room. Reconnect after changing networks and confirm that the old peers disappear.

Use physical devices to verify browser ↔ Android, browser ↔ iOS, browser ↔ desktop, and browser ↔ browser. Send a file, text, and a link in both directions for each pair. Confirm recipient approval and the verification code, and compare file contents. Repeat with two native apps over LAN TCP.

On different networks, enter the same room code on web and native, finish a transfer, then return to automatic discovery. If the production retest confirms that devices on the same Wi-Fi reach the Worker over different address families, continue with the IPv4 ticket rollout. If two browsers discover each other but a direct WebRTC connection fails on a restricted network, verify TURN with temporary credentials.

The Worker stores cumulative WebSocket upgrade counts by IP family and outcome in a Durable Object. Set the optional `DISCOVERY_METRICS_TOKEN` Worker secret to read them at `GET /metrics/discovery` with an `Authorization: Bearer <token>` header. The counters contain no IP addresses, room codes, or device names.

Run the local quality checks before pushing changes.

```bash
cd webSignaling && bun run typecheck && bun run test
cd ../webApp && bun run typecheck && bun run test && bun run build && bun run verify:seo
```
