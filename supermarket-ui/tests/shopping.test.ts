import { strict as assert } from 'node:assert';
import { test } from 'node:test';
import { decimalInr, formatInr, paise } from '../src/app/core/money';
import { clearCheckoutKey, getCheckoutKey } from '../src/app/core/checkout-key';

test('cart arithmetic remains exact in integer paise and formats with Indian grouping', () => {
  assert.equal(3n * paise(0.1) + paise('0.09'), 39n);
  assert.equal(decimalInr(paise('1234567.8')), '1234567.80');
  assert.equal(formatInr(paise(1234567.8)), '₹12,34,567.80');
  assert.equal(formatInr(9_007_199_254_740_993n), '₹9,00,71,99,25,47,409.93');
  assert.throws(() => paise('1.001'));
});

test('checkout retries reuse the saved key, and a stale completion cannot clear a newer key', () => {
  const values = new Map<string, string>();
  const storage: Storage = {
    get length() { return values.size; },
    clear: () => values.clear(),
    getItem: key => values.get(key) ?? null,
    key: index => [...values.keys()][index] ?? null,
    removeItem: key => { values.delete(key); },
    setItem: (key, value) => { values.set(key, value); },
  };
  assert.equal(getCheckoutKey(storage, 'cart-a', () => 'original'), 'original');
  assert.equal(getCheckoutKey(storage, 'cart-a', () => 'unused'), 'original');
  assert.equal(getCheckoutKey(storage, 'cart-b', () => 'independent'), 'independent');
  clearCheckoutKey(storage, 'cart-a', 'original');
  assert.equal(getCheckoutKey(storage, 'cart-a', () => 'new'), 'new');
  clearCheckoutKey(storage, 'cart-a', 'original');
  assert.equal(storage.getItem('cart-a'), 'new');
});
