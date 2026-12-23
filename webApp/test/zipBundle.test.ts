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

it('does not create traversal or reserved-name archive entries', async () => {
  const { unzipSync } = await import('fflate');
  const file = new File(['content'], 'file.txt');
  Object.defineProperty(file, 'webkitRelativePath', { value: '../CON/../../file.txt' });
  const zipped = await zipTransferItems([createFileTransferItem('id', file)]);
  const archive = unzipSync(new Uint8Array(await zipped.file!.arrayBuffer()));
  expect(Object.keys(archive)).toEqual(['_CON/file.txt']);
});
