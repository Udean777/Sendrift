import type { TransferHistoryRecord } from '../transfer/models';

const DB_NAME = 'sendrift_web_db';
const DB_VERSION = 2;
const STORE_NAME = 'transfer_history';
const BLOB_STORE_NAME = 'history_blobs';

export const MAX_HISTORY_BLOB_BYTES = 25 * 1024 * 1024;
const MAX_TOTAL_HISTORY_BLOB_BYTES = 100 * 1024 * 1024;

interface StoredBlobEntry {
  key: string;
  recordId: string;
  sizeBytes: number;
  timestampMs: number;
  blob: Blob;
}

export interface HistoryStore {
  listRecords(): Promise<TransferHistoryRecord[]>;
  addRecord(record: TransferHistoryRecord): Promise<void>;
  deleteRecord(id: string): Promise<void>;
  clearAll(): Promise<void>;
  saveItemBlob?(recordId: string, itemId: string, blob: Blob, timestampMs?: number): Promise<void>;
  getItemBlob?(recordId: string, itemId: string): Promise<Blob | null>;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function isNonnegativeNumber(value: unknown): value is number {
  return typeof value === 'number' && Number.isFinite(value) && value >= 0;
}

function isOptionalString(value: unknown): boolean {
  return value == null || typeof value === 'string';
}

function isValidHistoryRecord(value: unknown): value is TransferHistoryRecord {
  if (!isRecord(value)) return false;
  return typeof value.id === 'string' && Boolean(value.id) && typeof value.sessionId === 'string' &&
    typeof value.peerName === 'string' && typeof value.peerOs === 'string' && typeof value.summary === 'string' &&
    (value.direction === 'SENT' || value.direction === 'RECEIVED') &&
    typeof value.status === 'string' && ['COMPLETED', 'FAILED', 'CANCELLED', 'DECLINED'].includes(value.status) &&
    isNonnegativeNumber(value.totalBytes) && Number.isSafeInteger(value.totalBytes) &&
    isNonnegativeNumber(value.itemCount) && Number.isSafeInteger(value.itemCount) &&
    isNonnegativeNumber(value.timestampMs) && value.timestampMs <= 8.64e15 &&
    isNonnegativeNumber(value.durationMs) && isOptionalString(value.folderName) &&
    (value.items === undefined || (Array.isArray(value.items) && value.items.length <= 1024 &&
      value.items.every((item: unknown) => isRecord(item) && typeof item.id === 'string' &&
        typeof item.fileName === 'string' && typeof item.mimeType === 'string' &&
        isNonnegativeNumber(item.sizeBytes) && Number.isSafeInteger(item.sizeBytes) &&
        typeof item.kind === 'string' && ['FILE', 'MEDIA', 'TEXT', 'LINK'].includes(item.kind) &&
        isOptionalString(item.relativePath) && isOptionalString(item.textContent) &&
        (item.previewDataUrl == null || (typeof item.previewDataUrl === 'string' &&
          /^data:image\/(?:jpeg|png|webp);base64,[A-Za-z0-9+/=]+$/.test(item.previewDataUrl))))));
}

export function createMemoryHistoryStore(): HistoryStore {
  const items = new Map<string, TransferHistoryRecord>();
  const blobs = new Map<string, StoredBlobEntry>();

  return {
    async listRecords() {
      return [...items.values()].sort((a, b) => b.timestampMs - a.timestampMs);
    },
    async addRecord(record) {
      if (isValidHistoryRecord(record)) items.set(record.id, record);
    },
    async deleteRecord(id) {
      items.delete(id);
      for (const [key, entry] of blobs.entries()) {
        if (entry.recordId === id) blobs.delete(key);
      }
    },
    async clearAll() {
      items.clear();
      blobs.clear();
    },
    async saveItemBlob(recordId, itemId, blob, timestampMs = Date.now()) {
      if (blob.size <= 0 || blob.size > MAX_HISTORY_BLOB_BYTES) return;
      const key = `${recordId}:${itemId}`;
      blobs.set(key, { key, recordId, sizeBytes: blob.size, timestampMs, blob });
      let total = 0;
      for (const entry of blobs.values()) total += entry.sizeBytes;
      if (total > MAX_TOTAL_HISTORY_BLOB_BYTES) {
        const ordered = [...blobs.values()].sort((a, b) => a.timestampMs - b.timestampMs);
        for (const old of ordered) {
          if (total <= MAX_TOTAL_HISTORY_BLOB_BYTES) break;
          blobs.delete(old.key);
          total -= old.sizeBytes;
        }
      }
    },
    async getItemBlob(recordId, itemId) {
      return blobs.get(`${recordId}:${itemId}`)?.blob ?? null;
    },
  };
}

function openDatabase(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, DB_VERSION);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        const store = db.createObjectStore(STORE_NAME, { keyPath: 'id' });
        store.createIndex('timestampMs', 'timestampMs', { unique: false });
      }
      if (!db.objectStoreNames.contains(BLOB_STORE_NAME)) {
        const blobStore = db.createObjectStore(BLOB_STORE_NAME, { keyPath: 'key' });
        blobStore.createIndex('recordId', 'recordId', { unique: false });
        blobStore.createIndex('timestampMs', 'timestampMs', { unique: false });
      }
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error ?? new Error('Failed to open IndexedDB'));
  });
}

export function createHistoryStore(): HistoryStore {
  const memoryFallback = createMemoryHistoryStore();

  const withStore = async <T>(
    storeName: string,
    mode: IDBTransactionMode,
    run: (store: IDBObjectStore) => IDBRequest<T>,
  ): Promise<T> => {
    const db = await openDatabase();
    return new Promise((resolve, reject) => {
      const tx = db.transaction(storeName, mode);
      const store = tx.objectStore(storeName);
      const request = run(store);
      request.onsuccess = () => resolve(request.result);
      request.onerror = () => reject(request.error ?? new Error('IndexedDB operation failed'));
      tx.oncomplete = () => db.close();
      tx.onerror = () => db.close();
    });
  };

  const hasIndexedDb = (): boolean => typeof indexedDB !== 'undefined';

  return {
    async listRecords() {
      if (!hasIndexedDb()) return memoryFallback.listRecords();
      try {
        const records = await withStore<unknown[]>(STORE_NAME, 'readonly', (store) => store.getAll());
        return records.filter(isValidHistoryRecord).sort((a, b) => b.timestampMs - a.timestampMs);
      } catch {
        return memoryFallback.listRecords();
      }
    },

    async addRecord(record) {
      if (!isValidHistoryRecord(record)) return;
      await memoryFallback.addRecord(record);
      if (!hasIndexedDb()) return;
      try {
        await withStore(STORE_NAME, 'readwrite', (store) => store.put(record));
      } catch {
        // Memory fallback already captured the record for this session
      }
    },

    async deleteRecord(id) {
      await memoryFallback.deleteRecord(id);
      if (!hasIndexedDb()) return;
      try {
        await withStore(STORE_NAME, 'readwrite', (store) => store.delete(id));
        const db = await openDatabase();
        await new Promise<void>((resolve) => {
          const tx = db.transaction(BLOB_STORE_NAME, 'readwrite');
          const store = tx.objectStore(BLOB_STORE_NAME);
          const index = store.index('recordId');
          const req = index.getAllKeys(IDBKeyRange.only(id));
          req.onsuccess = () => {
            for (const key of req.result) store.delete(key);
          };
          tx.oncomplete = () => {
            db.close();
            resolve();
          };
          tx.onerror = () => {
            db.close();
            resolve();
          };
        });
      } catch {
        // Memory fallback already removed the record for this session.
      }
    },

    async clearAll() {
      await memoryFallback.clearAll();
      if (!hasIndexedDb()) return;
      try {
        await withStore(STORE_NAME, 'readwrite', (store) => store.clear());
        await withStore(BLOB_STORE_NAME, 'readwrite', (store) => store.clear());
      } catch {
        // Memory fallback already cleared records for this session.
      }
    },

    async saveItemBlob(recordId, itemId, blob, timestampMs = Date.now()) {
      if (blob.size <= 0 || blob.size > MAX_HISTORY_BLOB_BYTES) return;
      await memoryFallback.saveItemBlob?.(recordId, itemId, blob, timestampMs);
      if (!hasIndexedDb()) return;
      try {
        const key = `${recordId}:${itemId}`;
        await withStore(BLOB_STORE_NAME, 'readwrite', (store) =>
          store.put({ key, recordId, sizeBytes: blob.size, timestampMs, blob } satisfies StoredBlobEntry),
        );
        const all = await withStore<StoredBlobEntry[]>(BLOB_STORE_NAME, 'readonly', (store) => store.getAll());
        let total = all.reduce((sum, entry) => sum + entry.sizeBytes, 0);
        if (total > MAX_TOTAL_HISTORY_BLOB_BYTES) {
          const sorted = [...all].sort((a, b) => a.timestampMs - b.timestampMs);
          const toDelete: string[] = [];
          for (const entry of sorted) {
            if (total <= MAX_TOTAL_HISTORY_BLOB_BYTES) break;
            toDelete.push(entry.key);
            total -= entry.sizeBytes;
          }
          if (toDelete.length > 0) {
            const db = await openDatabase();
            await new Promise<void>((resolve) => {
              const tx = db.transaction(BLOB_STORE_NAME, 'readwrite');
              const store = tx.objectStore(BLOB_STORE_NAME);
              for (const k of toDelete) store.delete(k);
              tx.oncomplete = () => {
                db.close();
                resolve();
              };
              tx.onerror = () => {
                db.close();
                resolve();
              };
            });
          }
        }
      } catch {
        // Memory fallback already captured the blob for this session
      }
    },

    async getItemBlob(recordId, itemId) {
      if (!hasIndexedDb()) return (await memoryFallback.getItemBlob?.(recordId, itemId)) ?? null;
      try {
        const entry = await withStore<StoredBlobEntry | undefined>(BLOB_STORE_NAME, 'readonly', (store) =>
          store.get(`${recordId}:${itemId}`),
        );
        return entry?.recordId === recordId && entry.blob instanceof Blob && entry.blob.size <= MAX_HISTORY_BLOB_BYTES
          ? entry.blob : (await memoryFallback.getItemBlob?.(recordId, itemId)) ?? null;
      } catch {
        return (await memoryFallback.getItemBlob?.(recordId, itemId)) ?? null;
      }
    },
  };
}

export const historyStore = createHistoryStore();
