export function getCheckoutKey(storage: Storage, storageKey: string, create: () => string): string {
  const existing = storage.getItem(storageKey);
  if (existing) return existing;
  const key = create();
  storage.setItem(storageKey, key);
  return key;
}

export function clearCheckoutKey(storage: Storage, storageKey: string, key: string): void {
  if (storage.getItem(storageKey) === key) storage.removeItem(storageKey);
}
