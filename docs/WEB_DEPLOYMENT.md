# Sendrift Web Deployment Guide

> [← Back to README](../README.md) · [Installation](INSTALL.md) · [Development Setup](SETUP.md) · [Architecture](ARCHITECTURE.md)

This guide covers running **Sendrift Web** (`webApp/` + `webSignaling/`) locally and deploying it to **Cloudflare Pages** + **Cloudflare Workers (Durable Objects)** using **Bun**.

---

## Architecture Summary

- **`webApp/`**: Astro 5 + Tailwind CSS v4 static site (`/`, `/download`, `/how-it-works`, `/privacy`) with a React 19 island strictly isolated to `/app`.
- **`webSignaling/`**: Cloudflare Worker and Durable Objects providing:
  - **Automatic discovery** uses a daily hash of the public IPv4 address or IPv6 /64 prefix from `CF-Connecting-IP` to find potential peers. Keep Cloudflare Pseudo IPv4 header overwriting disabled so the Worker receives the IPv6 address.
  - **Private invitations** use `PrivateRelayRoom` to pair two participants across networks with expiring admission tokens and end-to-end encryption for relayed contents.
  - **Automatic discovery and legacy rooms** use `SignalingRoom`. Legacy deployments can accept six-letter-or-digit room codes when `LEGACY_RELAY_ENABLED` is enabled.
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

### Production environments and credentials

Create the `production-signaling` and `production-pages` GitHub environments with production branch restrictions and the required review protections. Pre-create the Pages project using an administrator account. The deployment workflow uses the locked Wrangler version from `webSignaling` for both jobs.

| Secret | Scope |
|---|---|
| `CLOUDFLARE_API_TOKEN` | Worker deployment (Workers Scripts: Edit), Durable Object migration, and Pages deployment (Cloudflare Pages: Edit) |
| `CLOUDFLARE_ACCOUNT_ID` | Sendrift account ID |

Set both as repository secrets, or as environment secrets in **both** `production-signaling` and `production-pages`. The workflow reads the same token in each job, so a token scoped to only one of the two products will fail the other job.

### Optional GitHub Repository Variables
Add these under **Settings -> Secrets and variables -> Actions -> Variables** (one signaling URL variable is required for official native releases):

| Variable | Default | Purpose |
|---|---|---|
| `CLOUDFLARE_PAGES_PROJECT` | `sendrift` | Pre-created Cloudflare Pages project name |
| `PUBLIC_SITE_URL` | `https://<project>.pages.dev` | Custom domain URL for canonical links, sitemap, and `robots.txt` |
| `PUBLIC_SIGNALING_URL` | Auto-detected from deployed Worker (`wss://.../ws`) | Override if using a custom Worker domain |
| `ALLOWED_ORIGINS` | `https://sendrift.pages.dev` | Exact HTTPS origins, separated by commas |
| `SENDRIFT_ENFORCE_CSP` | `false` | Set to `true` after staging passes the report-only browser checks |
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
   https://sendrift.pages.dev,https://your-custom-domain.com
   ```
4. Verify the live health endpoint:
   ```bash
   curl https://sendrift-signaling.<your-subdomain>.workers.dev/health
   ```

---

### Deploy `webApp` to Cloudflare Pages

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

The native app for iOS and iPadOS is not yet stable. We recommend using [Sendrift Web](https://sendrift.pages.dev/app) on iPhone and iPad. Test native builds separately.

Use physical devices to verify browser ↔ Android, browser ↔ iOS, browser ↔ desktop, and browser ↔ browser. Send a file, text, and a link in both directions for each pair. Confirm recipient approval and the verification code, and compare file contents. Repeat with two native apps over LAN TCP.

On different networks, create a private invitation. Join with the copied private invitation code or link, or scan the invitation QR code in Sendrift Web. Test both directions. A private invitation code is distinct from the legacy 6-character room code. Try the original invitation after joining, then reconnect through the existing session. Test an expired invitation and verify that a separate room has no access to those participants. The WebRTC client includes STUN servers. When those cannot establish a direct channel, check that the transfer falls back to the WebSocket relay.

The current discovery counters sample 10% of upgrades by IP family and outcome. Set the optional `DISCOVERY_METRICS_TOKEN` Worker secret to enable durable counters and read them at `GET /metrics/discovery` with an `Authorization: Bearer <token>` header. Invocation logging and automatic tracing are disabled while legacy requests carry identifying query parameters. Use sampled structured logs to inspect upgrade outcomes. Confirm log exports exclude request URLs and headers before enabling any automatic tracing.

### Staging and relay cutover

1. Deploy `webSignaling` with `--env preview` and use a separately provisioned `sendrift-preview` Pages project. Verify its Wrangler bindings resolve to the preview Worker and its own Durable Object namespaces. Restrict preview access in the dashboard and use the exact staging Pages origin.
2. Build staging Pages against its secure signaling URL with CSP in report-only mode. Check the browser console during discovery, private invitations, QR display, approval, media/file save, and text/link receipt. After the staging check succeeds, enable CSP enforcement via `SENDRIFT_ENFORCE_CSP`.
3. Review the crypto implementation independently. Run the web and Kotlin protocol-vector tests and record physical device results for all four platforms before promoting production settings. The production configuration in `wrangler.jsonc` enables both `PRIVATE_RELAY_ENABLED` and `LEGACY_RELAY_ENABLED`. Preview enables private relay and disables legacy relay. Verify quotas under simultaneous clients and check rejection, connection, and transfer errors. Pair creation is capped by the `PAIR_CREATION` rate limit (10 per minute per IP) on top of the `WS_ADMISSION` upgrade budget. If the Worker uses an administered zone, verify its WAF rules apply to the signaling hostname and upgrade path.
4. Publish the hardened clients and announce the legacy sunset **30 days after all four platforms are available**. Track legacy usage and connection errors over the transition.
5. At the authorized cutoff, set production `LEGACY_RELAY_ENABLED` to `false` and deploy. Check that old code rooms return 410, existing legacy connections can no longer relay, and automatic discovery and local native TCP still work. If a rollback is required after cutoff, select a verified v2 configuration that keeps legacy relay disabled.

To verify the native transport against your local Worker, run `bun run dev` in `webSignaling`, then use a separate terminal from the repository root.

```bash
SENDRIFT_TEST_LOCAL_WORKER=ws://127.0.0.1:8787/ws ./gradlew :shared:jvmTest --tests '*JvmPrivateRelayTransportTest'
```

Run the local quality checks before pushing changes.

```bash
cd webSignaling && bun run typecheck && bun run test
cd ../webApp && bun run typecheck && bun run test && bun run build && bun run verify:seo
```
