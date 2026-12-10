import { HttpErrorResponse } from '@angular/common/http';
import { computed, DestroyRef, inject, Injectable, signal } from '@angular/core';
import { Api, errorMessage } from './api.service';
import { clearCheckoutKey, getCheckoutKey } from './checkout-key';
import { CartItem, Product, Receipt, Stock } from './models';
import { paise } from './money';
import { SessionService } from './session.service';

interface CartLine extends CartItem {
  product: Product | null;
  stock: Stock | null;
}

@Injectable({ providedIn: 'root' })
export class CartStore {
  private readonly api = inject(Api);
  private readonly customer = inject(SessionService).session().customerId;
  private readonly attemptKey = `supermarket-checkout-${this.customer}`;
  private revision = 0;

  readonly lines = signal<CartLine[]>([]);
  readonly busy = signal(false);
  readonly refreshing = signal(false);
  readonly loaded = signal(false);
  private readonly actionError = signal('');
  private readonly connectionError = signal('');
  readonly error = computed(() => this.actionError() || this.connectionError());
  readonly receipt = signal<Receipt | null>(null);
  readonly pending = signal(this.customer !== null && localStorage.getItem(this.attemptKey) !== null);
  readonly count = computed(() => this.lines().reduce((count, line) => count + line.quantity, 0));
  readonly total = computed(() => this.lines().reduce((sum, line) =>
    sum + (line.product ? paise(line.product.unitPrice) * BigInt(line.quantity) : 0n), 0n));
  readonly unavailable = computed(() => this.lines().some(line =>
    !line.product?.isActive || (line.stock?.availableQuantity ?? 0) < line.quantity));

  constructor() {
    const updatePending = (event: StorageEvent) => {
      if (event.key === this.attemptKey) this.pending.set(event.newValue !== null);
    };
    window.addEventListener('storage', updatePending);
    inject(DestroyRef).onDestroy(() => window.removeEventListener('storage', updatePending));
  }

  async reload(): Promise<void> {
    if (!this.customer) return;
    const revision = ++this.revision;
    this.refreshing.set(true);
    let detailsUnavailable = false;
    try {
      const cart = await this.api.cart(this.customer);
      const lines = await Promise.all(cart.items.map(async item => {
        const [product, stock] = await Promise.all([
          this.api.product(item.productId).catch(error => {
            if (!(error instanceof HttpErrorResponse && error.status === 404)) detailsUnavailable = true;
            return null;
          }),
          this.api.stock(item.productId).catch(() => {
            detailsUnavailable = true;
            return null;
          }),
        ]);
        return { ...item, product, stock };
      }));
      if (revision === this.revision) {
        this.lines.set(lines);
        this.loaded.set(true);
        this.connectionError.set(detailsUnavailable ? 'Some cart item details could not be loaded.' : '');
      }
    } catch (error) {
      if (revision === this.revision) this.connectionError.set(errorMessage(error));
    } finally {
      if (revision === this.revision) this.refreshing.set(false);
    }
  }

  quantity(productId: number): number {
    return this.lines().find(line => line.productId === productId)?.quantity ?? 0;
  }

  change(productId: number, target: number): Promise<void> {
    const customer = this.customer;
    if (!customer) return Promise.resolve();
    return this.mutate(() => {
      if (target === 0) return this.api.remove(customer, productId);
      if (this.quantity(productId) === 0) return this.api.add(customer, productId);
      return this.api.update(customer, productId, target);
    });
  }

  clear(): Promise<void> {
    const customer = this.customer;
    return customer ? this.mutate(() => this.api.clear(customer)) : Promise.resolve();
  }

  async checkout(): Promise<void> {
    if (!this.customer || this.busy()) return;
    this.busy.set(true);
    this.actionError.set('');
    try {
      const claim = () => getCheckoutKey(localStorage, this.attemptKey, () => crypto.randomUUID());
      const key = navigator.locks ? await navigator.locks.request(this.attemptKey, claim) : claim();
      this.pending.set(true);
      let receipt: Receipt;
      try {
        receipt = await this.api.checkout(this.customer, key);
      } catch (error) {
        if (error instanceof HttpErrorResponse && (error.status === 400 ||
            (error.status === 404 && error.error?.detail === 'Product record not found') ||
            (error.status === 409 && (
              error.error?.detail === 'Stock deduction was rejected' ||
              error.error?.detail === 'A product in the cart is no longer active'
            )))) {
          clearCheckoutKey(localStorage, this.attemptKey, key);
          this.pending.set(localStorage.getItem(this.attemptKey) !== null);
          this.actionError.set(errorMessage(error));
          await this.reload();
        } else {
          this.actionError.set('Checkout could not be confirmed. Retry checkout to recover the same purchase.');
        }
        return;
      }
      this.receipt.set(receipt);
      this.lines.set([]);
      ++this.revision;
      clearCheckoutKey(localStorage, this.attemptKey, key);
      this.pending.set(localStorage.getItem(this.attemptKey) !== null);
      await this.reload();
    } catch (error) {
      this.actionError.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }

  private async mutate(action: () => Promise<unknown>): Promise<void> {
    if (this.busy() || this.pending()) return;
    this.busy.set(true);
    this.actionError.set('');
    this.receipt.set(null);
    try {
      await action();
    } catch (error) {
      this.actionError.set(errorMessage(error));
    } finally {
      await this.reload();
      this.busy.set(false);
    }
  }
}
