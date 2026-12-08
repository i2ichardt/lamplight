import type { BookMeta, Chapter } from "@/lib/reader/model";

const DB_NAME = "lamplight";
const DB_VERSION = 1;

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, DB_VERSION);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains("meta")) db.createObjectStore("meta", { keyPath: "id" });
      if (!db.objectStoreNames.contains("body")) db.createObjectStore("body");
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
  });
}

function txDone(tx: IDBTransaction): Promise<void> {
  return new Promise((resolve, reject) => {
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
    tx.onabort = () => reject(tx.error);
  });
}

export async function listBooks(): Promise<BookMeta[]> {
  const db = await openDb();
  const tx = db.transaction("meta", "readonly");
  const store = tx.objectStore("meta");
  const rows = await new Promise<BookMeta[]>((resolve, reject) => {
    const request = store.getAll();
    request.onsuccess = () => resolve(request.result as BookMeta[]);
    request.onerror = () => reject(request.error);
  });
  await txDone(tx);
  return rows.sort((a, b) => b.addedAt - a.addedAt);
}

export async function putBook(meta: BookMeta, chapters?: Chapter[]): Promise<void> {
  const db = await openDb();
  const tx = db.transaction(chapters ? ["meta", "body"] : ["meta"], "readwrite");
  tx.objectStore("meta").put(meta);
  if (chapters) tx.objectStore("body").put(chapters, meta.id);
  await txDone(tx);
}

export async function getChapters(id: string): Promise<Chapter[] | null> {
  const db = await openDb();
  const tx = db.transaction("body", "readonly");
  const chapters = await new Promise<Chapter[] | null>((resolve, reject) => {
    const request = tx.objectStore("body").get(id);
    request.onsuccess = () => resolve((request.result as Chapter[] | undefined) ?? null);
    request.onerror = () => reject(request.error);
  });
  await txDone(tx);
  return chapters;
}

export async function deleteBook(id: string): Promise<void> {
  const db = await openDb();
  const tx = db.transaction(["meta", "body"], "readwrite");
  tx.objectStore("meta").delete(id);
  tx.objectStore("body").delete(id);
  await txDone(tx);
}
