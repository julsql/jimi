// The per-install secret that proves to the API this device owns its userId
// (the server only keeps its hash). Free of React Native imports so it can be
// unit-tested with node.

export const CLIENT_KEY_HEADER = 'X-Jimi-Key';

const STORAGE_KEY = 'jimi.clientKey';

export interface KeyStorage {
  getItem(key: string): Promise<string | null>;
  setItem(key: string, value: string): Promise<unknown>;
}

export function createClientKey(
  storage: KeyStorage,
  randomBytes: () => Uint8Array,
): () => Promise<string> {
  // Shared promise: concurrent first calls must not generate two keys.
  let pending: Promise<string> | null = null;

  async function loadOrCreate(): Promise<string> {
    const fresh = () =>
      Array.from(randomBytes(), (b) => b.toString(16).padStart(2, '0')).join('');
    try {
      const existing = await storage.getItem(STORAGE_KEY);
      if (existing) return existing;
      const key = fresh();
      await storage.setItem(STORAGE_KEY, key);
      return key;
    } catch {
      // Storage unavailable (private mode…): session-only, like the userId.
      return fresh();
    }
  }

  return () => (pending ??= loadOrCreate());
}
