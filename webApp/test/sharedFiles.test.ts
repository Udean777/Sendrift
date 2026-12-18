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

  it.each([0, 2, 1.5, '1'])('rejects inconsistent metadata (%s) and clears the cache', async (count) => {
    const remove = shareCache(count);
    await expect(readSharedFiles()).rejects.toThrow();
    expect(remove).toHaveBeenCalledWith('sendrift-share-v1');
  });
});
