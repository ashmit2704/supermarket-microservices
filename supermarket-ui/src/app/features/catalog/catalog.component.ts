import { Component, DestroyRef, inject, signal } from '@angular/core';
import { Api, errorMessage } from '../../core/api.service';
import { CartStore } from '../../core/cart.store';
import { catalogRevisionKey } from '../../core/catalog-refresh';
import { formatInr, paise } from '../../core/money';
import { Page, Product, Stock } from '../../core/models';

interface CatalogProduct extends Product {
  stock: Stock | null | undefined;
}

@Component({
  selector: 'app-catalog',
  templateUrl: './catalog.component.html',
})
export class CatalogComponent {
  private readonly api = inject(Api);
  protected readonly cart = inject(CartStore);
  protected readonly results = signal<Page<CatalogProduct> | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal('');
  protected readonly price = (value: number) => formatInr(paise(value));
  private search = '';
  private category = '';
  private page = 0;
  private revision = 0;
  private refreshing = false;

  constructor() {
    void this.load(true);
    const refresh = () => {
      if (!document.hidden && !this.refreshing) void this.load();
    };
    const timer = window.setInterval(refresh, 5000);
    const onCatalogChange = (event: StorageEvent) => {
      if (event.key === catalogRevisionKey && !document.hidden) void this.load();
    };
    window.addEventListener('focus', refresh);
    window.addEventListener('storage', onCatalogChange);
    const destroy = inject(DestroyRef);
    destroy.onDestroy(() => {
      window.clearInterval(timer);
      window.removeEventListener('focus', refresh);
      window.removeEventListener('storage', onCatalogChange);
      ++this.revision;
    });
  }

  protected filter(search: string, category: string): void {
    this.search = search.trim();
    this.category = category.trim();
    this.page = 0;
    void this.load(true);
  }

  protected navigate(page: number): void {
    this.page = page;
    void this.load(true);
  }

  protected async change(productId: number, quantity: number): Promise<void> {
    await this.cart.change(productId, quantity);
    await this.load();
  }

  private async load(showLoading = false): Promise<void> {
    const revision = ++this.revision;
    this.refreshing = true;
    if (showLoading) this.loading.set(true);
    try {
      const page = await this.api.products(this.page, this.search, this.category);
      if (revision !== this.revision) return;
      if (this.page > 0 && page.content.length === 0) {
        this.page = Math.max(0, page.totalPages - 1);
        await this.load(showLoading);
        return;
      }
      const content = await Promise.all(page.content.map(async product => ({
        ...product,
        stock: await this.api.stock(product.id).catch(() => undefined),
      })));
      if (revision === this.revision) {
        this.results.set({ ...page, content });
        this.error.set('');
      }
    } catch (error) {
      if (revision === this.revision) this.error.set(errorMessage(error));
    } finally {
      if (revision === this.revision) {
        this.loading.set(false);
        this.refreshing = false;
      }
    }
  }
}
