import type { TransferHistoryRecord } from '../transfer/models';

const DB_NAME = 'sendrift_web_db';
const DB_VERSION = 1;
const STORE_NAME = 'transfer_history';

export interface HistoryStore {
  listRecords(): Promise<TransferHistoryRecord[]>;
  addRecord(record: TransferHistoryRecord): Promise<void>;
  deleteRecord(id: string): Promise<void>;
  clearAll(): Promise<void>;
}

export function createMemoryHistoryStore(): HistoryStore {
  const items = new Map<string, TransferHistoryRecord>();

  return {
    async listRecords() {
      return [...items.values()].sort((a, b) => b.timestampMs - a.timestampMs);
    },
    async addRecord(record) {
      items.set(record.id, record);
    },
    async deleteRecord(id) {
      items.delete(id);
    },
    async clearAll() {
      items.clear();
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
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error ?? new Error('Failed to open IndexedDB'));
  });
}

export function createHistoryStore(): HistoryStore {
  const memoryFallback = createMemoryHistoryStore();

  const withStore = async <T>(
    mode: IDBTransactionMode,
    run: (store: IDBObjectStore) => IDBRequest<T>,
  ): Promise<T> => {
    const db = await openDatabase();
    return new Promise((resolve, reject) => {
      const tx = db.transaction(STORE_NAME, mode);
      const store = tx.objectStore(STORE_NAME);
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
        const records = await withStore<TransferHistoryRecord[]>('readonly', (store) => store.getAll());
        return records.sort((a, b) => b.timestampMs - a.timestampMs);
      } catch {
        return memoryFallback.listRecords();
      }
    },

    async addRecord(record) {
      await memoryFallback.addRecord(record);
      if (!hasIndexedDb()) return;
      try {
        await withStore('readwrite', (store) => store.put(record));
      } catch {
        // Memory fallback already captured the record for this session
      }
    },

    async deleteRecord(id) {
      await memoryFallback.deleteRecord(id);
      if (!hasIndexedDb()) return;
      try {
        await withStore('readwrite', (store) => store.delete(id));
      } catch {
        // Memory fallback already removed the record for this session.
      }
    },

    async clearAll() {
      await memoryFallback.clearAll();
      if (!hasIndexedDb()) return;
      try {
        await withStore('readwrite', (store) => store.clear());
      } catch {
        // Memory fallback already cleared records for this session.
      }
    },
  };
}

export const historyStore = createHistoryStore();
