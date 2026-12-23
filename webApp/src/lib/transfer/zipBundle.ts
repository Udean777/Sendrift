import { zip } from 'fflate';
import {
  createFileTransferItem,
  generateId,
  sanitizeReceivedFileName,
  type TransferItem,
} from './models';

export async function zipTransferItems(
  items: TransferItem[],
  archiveName = 'sendrift-bundle.zip',
): Promise<TransferItem> {
  const fileItems = items.filter((item) => item.file);
  if (fileItems.length === 0) {
    throw new Error('No files available to compress.');
  }

  const entries: Record<string, Uint8Array> = Object.create(null);
  const usedNames = new Set<string>();

  for (const item of fileItems) {
    const file = item.file!;
    const rawPath =
      (file as File & { webkitRelativePath?: string }).webkitRelativePath?.trim() ||
      item.fileName;
    const entryName = ensureUniqueArchivePath(rawPath, usedNames);
    const bytes = new Uint8Array(await file.arrayBuffer());
    entries[entryName] = bytes;
  }

  const zipped = await new Promise<Uint8Array>((resolve, reject) => {
    zip(entries, { level: 6 }, (err, data) => {
      if (err) reject(err);
      else resolve(data);
    });
  });

  const archiveCopy = new Uint8Array(zipped.byteLength);
  archiveCopy.set(zipped);
  const archiveFile = new File([archiveCopy], archiveName, { type: 'application/zip' });
  return createFileTransferItem(generateId(), archiveFile);
}

function ensureUniqueArchivePath(rawPath: string, usedNames: Set<string>): string {
  const clean = rawPath.replaceAll('\\', '/').split('/')
    .filter((segment) => segment.trim() && segment.trim() !== '.' && segment.trim() !== '..')
    .map(sanitizeReceivedFileName).join('/') || 'file';
  if (!usedNames.has(clean)) {
    usedNames.add(clean);
    return clean;
  }
  const dot = clean.lastIndexOf('.');
  const base = dot > 0 ? clean.slice(0, dot) : clean;
  const ext = dot > 0 ? clean.slice(dot) : '';
  let counter = 2;
  while (usedNames.has(`${base}-${counter}${ext}`)) {
    counter += 1;
  }
  const unique = `${base}-${counter}${ext}`;
  usedNames.add(unique);
  return unique;
}

interface FileSystemEntryLike {
  isFile: boolean;
  isDirectory: boolean;
  name: string;
  file?: (success: (file: File) => void, error?: (err: unknown) => void) => void;
  createReader?: () => {
    readEntries: (success: (entries: FileSystemEntryLike[]) => void, error?: (err: unknown) => void) => void;
  };
}

export async function readDroppedTransferFiles(dataTransfer: DataTransfer): Promise<File[]> {
  const itemList = dataTransfer.items;
  if (!itemList || itemList.length === 0) {
    return Array.from(dataTransfer.files);
  }

  const entries: FileSystemEntryLike[] = [];
  for (const item of Array.from(itemList)) {
    const entry = (item as DataTransferItem & { webkitGetAsEntry?: () => FileSystemEntryLike | null }).webkitGetAsEntry?.();
    if (entry) entries.push(entry);
  }
  if (entries.length === 0) {
    return Array.from(dataTransfer.files);
  }

  const collected: File[] = [];
  for (const entry of entries) {
    await collectEntryFiles(entry, '', collected);
  }
  return collected.length > 0 ? collected : Array.from(dataTransfer.files);
}

async function collectEntryFiles(
  entry: FileSystemEntryLike,
  prefix: string,
  out: File[],
): Promise<void> {
  if (entry.isFile && entry.file) {
    const file = await new Promise<File | null>((resolve) => {
      entry.file!(
        (f) => resolve(f),
        () => resolve(null),
      );
    });
    if (file) {
      if (prefix && !(file as File & { webkitRelativePath?: string }).webkitRelativePath) {
        Object.defineProperty(file, 'webkitRelativePath', {
          value: `${prefix}${file.name}`,
          configurable: true,
        });
      }
      out.push(file);
    }
    return;
  }

  if (entry.isDirectory && entry.createReader) {
    const reader = entry.createReader();
    const nextPrefix = `${prefix}${entry.name}/`;
    while (true) {
      const batch = await new Promise<FileSystemEntryLike[]>((resolve) => {
        reader.readEntries(
          (items) => resolve(items),
          () => resolve([]),
        );
      });
      if (batch.length === 0) break;
      for (const child of batch) {
        await collectEntryFiles(child, nextPrefix, out);
      }
    }
  }
}
