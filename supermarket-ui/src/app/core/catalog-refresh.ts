export const catalogRevisionKey = 'supermarket-catalog-revision';

export function announceCatalogChange(): void {
  localStorage.setItem(catalogRevisionKey, crypto.randomUUID());
}
