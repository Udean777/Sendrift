import { describe, expect, it } from 'vitest';
import {
  extractRootFolderName,
  sanitizeRelativePath,
} from '../src/lib/transfer/models';

describe('folder relativePath helpers', () => {
  it('sanitizes relative paths and blocks traversal segments', () => {
    expect(sanitizeRelativePath('Vacation/beach.jpg')).toBe('Vacation/beach.jpg');
    expect(sanitizeRelativePath('../etc/passwd')).toBe('etc/passwd');
    expect(sanitizeRelativePath('single-file.txt')).toBeUndefined();
    expect(sanitizeRelativePath('folder\\sub\\note.txt')).toBe('folder/sub/note.txt');
  });

  it('extracts root folder name only when all items share one root folder', () => {
    expect(
      extractRootFolderName([
        { relativePath: 'Vacation/a.jpg' },
        { relativePath: 'Vacation/sub/b.jpg' },
      ]),
    ).toBe('Vacation');

    expect(
      extractRootFolderName([
        { relativePath: 'Vacation/a.jpg' },
        { relativePath: 'Work/b.pdf' },
      ]),
    ).toBeUndefined();

    expect(
      extractRootFolderName([
        { relativePath: 'Vacation/a.jpg' },
        { relativePath: undefined },
      ]),
    ).toBeUndefined();
  });
});
