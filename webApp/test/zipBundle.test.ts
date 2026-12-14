import { describe, expect, it } from 'vitest';
import { createFileTransferItem } from '../src/lib/transfer/models';
import { zipTransferItems } from '../src/lib/transfer/zipBundle';

describe('zipTransferItems', () => {
  it('bundles multiple files into a single zip TransferItem', async () => {
    const fileA = new File(['hello '.repeat(100)], 'a.txt', { type: 'text/plain' });
    const fileB = new File(['world '.repeat(100)], 'b.txt', { type: 'text/plain' });
    const items = [
      createFileTransferItem('id-1', fileA),
      createFileTransferItem('id-2', fileB),
    ];

    const zipped = await zipTransferItems(items, 'bundle.zip');
    expect(zipped.fileName).toBe('bundle.zip');
    expect(zipped.mimeType).toBe('application/zip');
    expect(zipped.sizeBytes).toBeGreaterThan(0);
    expect(zipped.sizeBytes).toBeLessThan(fileA.size + fileB.size);
  });
});
