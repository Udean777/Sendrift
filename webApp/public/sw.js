const SHELL_CACHE = 'sendrift-shell-dev';
const PRECACHE = [];
const SHARE_CACHE_PREFIX = 'sendrift-share-v2-';

self.addEventListener('install', (event) => {
  event.waitUntil(caches.open(SHELL_CACHE).then((cache) => cache.addAll(PRECACHE)));
});

self.addEventListener('activate', (event) => {
  event.waitUntil((async () => {
    const keys = await caches.keys();
    await Promise.all(keys
      .filter((key) => key.startsWith('sendrift-shell-') && key !== SHELL_CACHE)
      .map((key) => caches.delete(key)));
    await self.clients.claim();
  })());
});

self.addEventListener('message', (event) => {
  if (event.data?.type === 'SKIP_WAITING') event.waitUntil(self.skipWaiting());
});

self.addEventListener('fetch', (event) => {
  const url = new URL(event.request.url);
  if (url.origin !== self.location.origin) return;

  if (event.request.method === 'POST' && /^\/app\/?$/.test(url.pathname) && url.searchParams.get('shared') === '1') {
    event.respondWith(
      (async () => {
        const formData = await event.request.formData();
        const files = formData.getAll('files').filter((entry) => entry instanceof File);
        if (files.length < 1 || files.length > 1024) return new Response('Invalid shared file count', { status: 400 });
        const batch = crypto.randomUUID();
        const cacheName = SHARE_CACHE_PREFIX + batch;
        const cache = await caches.open(cacheName);
        try {
          for (const [index, file] of files.entries()) {
            await cache.put(
              `/_shared/file-${index}`,
              new Response(file, {
                headers: {
                  'Content-Type': file.type || 'application/octet-stream',
                  'X-Sendrift-Filename': encodeURIComponent(file.name || `shared-${index + 1}`),
                },
              }),
            );
          }
          await cache.put('/_shared/meta', new Response(JSON.stringify({ count: files.length })));
        } catch (error) {
          await caches.delete(cacheName);
          throw error;
        }
        return Response.redirect(new URL(`/app?shared=${batch}`, url).href, 303);
      })(),
    );
    return;
  }

  if (event.request.method !== 'GET') return;

  if (url.pathname.startsWith('/_astro/') || url.pathname.startsWith('/app-wasm/')) {
    event.respondWith((async () => {
      const cache = await caches.open(SHELL_CACHE);
      return (await cache.match(event.request)) ?? fetch(event.request);
    })());
    return;
  }

  if (event.request.mode === 'navigate' && /^\/app\/?$/.test(url.pathname)) {
    event.respondWith(fetch(event.request).catch(async () => {
      const cache = await caches.open(SHELL_CACHE);
      const shell = await cache.match('/app');
      if (!shell) return Response.error();
      // A hosting redirect can mark the cached response as redirected.
      return new Response(shell.body, { status: shell.status, headers: shell.headers });
    }));
  }
});
