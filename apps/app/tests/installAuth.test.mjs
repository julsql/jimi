import assert from 'node:assert/strict';
import { test } from 'node:test';
import { createClientKey } from '../api/installAuth.ts';

const bytes = () => new Uint8Array(32).fill(10);
const memory = (map = new Map()) => ({
  map,
  getItem: async (k) => map.get(k) ?? null,
  setItem: async (k, v) => void map.set(k, v),
});

test('generates a 256-bit key once and persists it', async () => {
  const storage = memory();
  let calls = 0;
  const get = createClientKey(storage, () => (calls++, bytes()));
  const [a, b] = await Promise.all([get(), get()]);
  assert.equal(a, '0a'.repeat(32));
  assert.equal(b, a);
  assert.equal(calls, 1);
  assert.equal(storage.map.get('jimi.clientKey'), a);
});

test('reuses the stored key', async () => {
  const storage = memory(new Map([['jimi.clientKey', 'stored']]));
  assert.equal(await createClientKey(storage, bytes)(), 'stored');
});

test('falls back to a session key when storage fails', async () => {
  const broken = {
    getItem: async () => {
      throw new Error('nope');
    },
    setItem: async () => {},
  };
  const get = createClientKey(broken, bytes);
  assert.equal(await get(), await get());
});
