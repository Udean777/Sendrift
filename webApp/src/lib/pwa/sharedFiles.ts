import { sanitizeReceivedFileName } from '../transfer/models';

// The share target service worker keeps files only until the composer opens.
export async function readSharedFiles(batch = '1'): Promise<File[]> {
  if (batch !== '1' && !/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(batch)) {
    throw new Error('Invalid share batch');
  }
  const name = batch === '1' ? 'sendrift-share-v1' : 'sendrift-share-v2-' + batch;
  const cache = await caches.open(name);
  try {
    const meta = await cache.match('/_shared/meta');
    const data: unknown = await meta?.json();
    if (
      !data ||
      typeof data !== 'object' ||
      !('count' in data) ||
      typeof data.count !== 'number' ||
      !Number.isSafeInteger(data.count) ||
      data.count < 1 || data.count > 1024 ||
      data.count >= (await cache.keys()).length
    ) {
      throw new Error('Invalid shared file count');
    }
    const files: File[] = [];
    for (let index = 0; index < data.count; index++) {
      const response = await cache.match('/_shared/file-' + index);
      if (!response) throw new Error('Missing shared file');
      const filename = response.headers.get('X-Sendrift-Filename');
      const blob = await response.blob();
      files.push(
        new File([blob], filename ? sanitizeReceivedFileName(decodeURIComponent(filename)) : 'shared-' + (index + 1), {
          type: blob.type,
        }),
      );
    }
    return files;
  } finally {
    await caches.delete(name);
  }
}
