import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { readSharedFiles } from '../src/lib/pwa/sharedFiles';

function shareCache(count: unknown) {
  const entries = new Map([
    ['/_shared/meta', Response.json({ count })],
    ['/_shared/file-0', new Response('sample', {
      headers: { 'X-Sendrift-Filename': 'my%20note.txt', 'Content-Type': 'text/plain' },
    })],
  ]);
  const remove = vi.fn();
  vi.stubGlobal('caches', {
    open: async () => ({ keys: async () => [...entries.keys()], match: async (key: string) => entries.get(key) }),
    delete: remove,
  });
  return remove;
}

describe('share target draft', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('preserves the original name, content type and bytes', async () => {
    const remove = shareCache(1);
    const [file] = await readSharedFiles();
    expect(file?.name).toBe('my note.txt');
    expect(file?.type).toBe('text/plain');
    expect(await file?.text()).toBe('sample');
    expect(remove).toHaveBeenCalledWith('sendrift-share-v1');
  });

  it('keeps concurrent share submissions separate until both are consumed', async () => {
    const origin = 'https://sendrift.test';
    const storage = new Map<string, Map<string, Response>>();
    const caches = {
      async open(name: string) {
        const entries = storage.get(name) ?? new Map<string, Response>();
        storage.set(name, entries);
        return {
          async put(key: string, value: Response) { entries.set(key, value); },
          async match(key: string) { return entries.get(key)?.clone(); },
          async keys() { return [...entries.keys()]; },
        };
      },
      async delete(name: string) { return storage.delete(name); },
    };
    type FetchEvent = { request: Request; respondWith(response: Promise<Response>): void };
    let handleFetch: ((event: FetchEvent) => void) | undefined;
    runInNewContext(readFileSync(new URL('../public/sw.js', import.meta.url), 'utf8'), {
      self: {
        location: { origin },
        addEventListener(kind: string, handler: (event: FetchEvent) => void) {
          if (kind === 'fetch') handleFetch = handler;
        },
      },
      URL, File, Response, caches, crypto,
    });
    vi.stubGlobal('caches', caches);
    function share(filename: string, contents: string) {
      const form = new FormData();
      form.set('files', new File([contents], filename));
      const request = new Request(origin + '/app?shared=1', { method: 'POST', body: form });
      return new Promise<Response>((resolve) => handleFetch?.({ request, respondWith: resolve }));
    }

    const responses = await Promise.all([share('one.txt', 'first'), share('two.txt', 'second')]);
    const batches = responses.map((response) =>
      new URL(response.headers.get('Location') ?? '').searchParams.get('shared') ?? '',
    );
    expect(new Set(batches).size).toBe(2);
    const [[first], [second]] = await Promise.all(batches.map((batch) => readSharedFiles(batch)));
    expect([first?.name, await first?.text()]).toEqual(['one.txt', 'first']);
    expect([second?.name, await second?.text()]).toEqual(['two.txt', 'second']);
    expect(storage.size).toBe(0);
  });

  it.each([0, 2, 1.5, '1'])('rejects inconsistent metadata (%s) and clears the cache', async (count) => {
    const remove = shareCache(count);
    await expect(readSharedFiles()).rejects.toThrow();
    expect(remove).toHaveBeenCalledWith('sendrift-share-v1');
  });
});
