import { Component, inject, signal } from '@angular/core';
import { Api, errorMessage } from '../../core/api.service';
import { announceCatalogChange } from '../../core/catalog-refresh';
import { decimalInr, formatInr, paise } from '../../core/money';
import { Page, Product, Stock } from '../../core/models';

@Component({
  selector: 'app-inventory',
  templateUrl: './inventory.component.html',
})
export class InventoryComponent {
  private readonly api = inject(Api);
  protected readonly results = signal<Page<Product> | null>(null);
  protected readonly selected = signal<Product | null>(null);
  protected readonly stock = signal<Stock | null>(null);
  protected readonly stockLoaded = signal(false);
  protected readonly busy = signal(false);
  protected readonly loading = signal(false);
  protected readonly error = signal('');
  protected readonly status = signal('');
  protected readonly sku = signal('');
  protected readonly name = signal('');
  protected readonly category = signal('');
  protected readonly unitPrice = signal('');
  protected readonly price = (value: number) => formatInr(paise(value));
  private search = '';
  private page = 0;

  constructor() {
    void this.load(0);
  }

  protected async filter(value: string): Promise<void> {
    this.search = value.trim();
    await this.load(0);
  }

  protected async load(page: number): Promise<void> {
    this.loading.set(true);
    try {
      const result = await this.api.products(page, this.search);
      this.page = Math.min(page, Math.max(0, result.totalPages - 1));
      this.results.set(this.page === page ? result : await this.api.products(this.page, this.search));
    } catch (error) {
      this.error.set(errorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }

  protected async edit(product: Product | null): Promise<void> {
    await this.run(async () => {
      this.setEditor(product);
      await this.loadStock(product);
    });
  }

  protected async saveProduct(): Promise<void> {
    await this.run(async () => {
      const amount = paise(this.unitPrice().trim());
      if (amount < 1n || amount > 9_999_999_999n) throw new Error('Enter a price from ₹0.01 to ₹99,999,999.99.');
      const product = await this.api.saveProduct({
        sku: this.sku().trim(), name: this.name().trim(), category: this.category().trim(),
        unitPrice: decimalInr(amount),
      }, this.selected()?.id ?? null);
      this.setEditor(product);
      this.status.set('Product saved.');
      announceCatalogChange();
      await Promise.all([this.load(this.page), this.loadStock(product)]);
    });
  }

  protected async saveStock(quantity: number): Promise<void> {
    const product = this.selected();
    if (!product || !this.stockLoaded()) return;
    await this.run(async () => {
      if (!Number.isInteger(quantity) || quantity < 0 || quantity > 2_147_483_647) throw new Error('Enter a valid stock quantity.');
      const current = this.stock();
      try {
        this.stock.set(await this.api.saveStock({
          productId: product.id, sku: product.sku, availableQuantity: quantity, version: current?.version,
        }, current !== null));
        this.status.set('Stock saved.');
        announceCatalogChange();
      } catch (error) {
        await this.loadStock(product);
        throw error;
      }
    });
  }

  protected async deleteStock(): Promise<void> {
    const product = this.selected();
    if (!product || !window.confirm(`Delete stock for ${product.name}?`)) return;
    await this.run(async () => {
      await this.api.deleteStock(product.id);
      this.stock.set(null);
      this.status.set('Stock deleted.');
      announceCatalogChange();
    });
  }

  protected async deleteProduct(): Promise<void> {
    const product = this.selected();
    if (!product || !window.confirm(`Delete ${product.name}?`)) return;
    await this.run(async () => {
      if (await this.api.stock(product.id)) throw new Error('Delete the stock record before deleting the product.');
      await this.api.deleteProduct(product.id);
      this.setEditor(null);
      this.stock.set(null);
      this.stockLoaded.set(false);
      this.status.set('Product deleted.');
      announceCatalogChange();
      await this.load(this.page);
    });
  }

  private setEditor(product: Product | null): void {
    this.selected.set(product);
    this.sku.set(product?.sku ?? '');
    this.name.set(product?.name ?? '');
    this.category.set(product?.category ?? '');
    this.unitPrice.set(product ? decimalInr(paise(product.unitPrice)) : '');
  }

  private async loadStock(product: Product | null): Promise<void> {
    this.stockLoaded.set(false);
    this.stock.set(null);
    if (product) {
      this.stock.set(await this.api.stock(product.id));
      this.stockLoaded.set(true);
    }
  }

  private async run(action: () => Promise<void>): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.status.set('');
    try {
      await action();
    } catch (error) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
