const SHELL_CACHE = 'sendrift-shell-v1';
const SHARE_CACHE = 'sendrift-share-v1';

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(SHELL_CACHE).then((cache) => cache.addAll(['/app', '/manifest.webmanifest'])).catch(() => undefined),
  );
  self.skipWaiting();
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(keys.filter((k) => k !== SHELL_CACHE && k !== SHARE_CACHE).map((k) => caches.delete(k))),
    ),
  );
  self.clients.claim();
});

self.addEventListener('fetch', (event) => {
  const url = new URL(event.request.url);
  if (url.origin !== self.location.origin) return;

  if (event.request.method === 'POST' && url.pathname === '/app' && url.searchParams.get('shared') === '1') {
    event.respondWith(
      (async () => {
        const formData = await event.request.formData();
        const files = formData.getAll('files').filter((entry) => entry instanceof File);
        const cache = await caches.open(SHARE_CACHE);
        await cache.put('/_shared/meta', new Response(JSON.stringify({ count: files.length })));
        await Promise.all(
          files.map((file, index) =>
            cache.put(
              `/_shared/file-${index}`,
              new Response(file, {
                headers: {
                  'Content-Type': file.type || 'application/octet-stream',
                  'X-Sendrift-Filename': encodeURIComponent(file.name || `shared-${index + 1}`),
                },
              }),
            ),
          ),
        );
        return Response.redirect('/app?shared=1', 303);
      })(),
    );
    return;
  }

  if (event.request.method !== 'GET') return;

  if (url.pathname.startsWith('/_astro/') || url.pathname.startsWith('/fonts/')) {
    event.respondWith(
      caches.match(event.request).then(
        (cached) =>
          cached ||
          fetch(event.request).then((response) => {
            if (response.ok) {
              const copy = response.clone();
              caches.open(SHELL_CACHE).then((cache) => cache.put(event.request, copy));
            }
            return response;
          }),
      ),
    );
    return;
  }

  if (url.pathname === '/app') {
    event.respondWith(
      fetch(event.request)
        .then((response) => {
          if (response.ok) {
            const copy = response.clone();
            caches.open(SHELL_CACHE).then((cache) => cache.put(event.request, copy));
          }
          return response;
        })
        .catch(() => caches.match('/app')),
    );
  }
});
