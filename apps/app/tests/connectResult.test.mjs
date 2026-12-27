import assert from 'node:assert/strict';
import { test } from 'node:test';
import { pendingFromUrl } from '../api/connectResult.ts';

test('reads the pending authorization from the web and native return URLs', () => {
  assert.equal(pendingFromUrl('https://x.test/connected?status=pending&pending=a-b_1'), 'a-b_1');
  assert.equal(pendingFromUrl('jimi://connected?pending=abc&status=pending'), 'abc');
});

test('returns null on an error return', () => {
  assert.equal(pendingFromUrl('jimi://connected?status=error'), null);
});
