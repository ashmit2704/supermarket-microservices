import { HttpClient, HttpContext, HttpContextToken, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom, timeout } from 'rxjs';
import { environment } from '../../environments/environment';
import { Cart, CartItem, Page, Product, ProductInput, Receipt, Stock, StockInput } from './models';

const checkoutKey = new HttpContextToken<string | null>(() => null);

export const checkoutInterceptor: HttpInterceptorFn = (request, next) => {
  const key = request.context.get(checkoutKey);
  return next(key ? request.clone({ setHeaders: { 'Idempotency-Key': key } }) : request);
};

export function errorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (typeof error.error?.detail === 'string') return error.error.detail;
    if (error.status === 0) return 'Could not reach SuperMarket. Check that the gateway is running.';
  }
  return error instanceof Error ? error.message : 'The request failed. Try again.';
}

@Injectable({ providedIn: 'root' })
export class Api {
  private readonly http = inject(HttpClient);
  private readonly url = environment.apiUrl;

  products(page: number, search = '', category = '') {
    return firstValueFrom(this.http.get<Page<Product>>(`${this.url}/products`, {
      params: { page, size: 12, search, category },
    }));
  }

  product(id: number) {
    return firstValueFrom(this.http.get<Product>(`${this.url}/products/${id}`));
  }

  saveProduct(input: ProductInput, id: number | null) {
    return firstValueFrom(id === null
      ? this.http.post<Product>(`${this.url}/products`, input)
      : this.http.put<Product>(`${this.url}/products/${id}`, input));
  }

  deleteProduct(id: number) {
    return firstValueFrom(this.http.delete<void>(`${this.url}/products/${id}`));
  }

  async stock(id: number): Promise<Stock | null> {
    try {
      return await firstValueFrom(this.http.get<Stock>(`${this.url}/stocks/${id}`));
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 404) return null;
      throw error;
    }
  }

  saveStock(input: StockInput, existing: boolean) {
    return firstValueFrom(existing
      ? this.http.put<Stock>(`${this.url}/stocks`, input)
      : this.http.post<Stock>(`${this.url}/stocks`, input));
  }

  deleteStock(id: number) {
    return firstValueFrom(this.http.delete<void>(`${this.url}/stocks/${id}`));
  }

  cart(customer: string) {
    return firstValueFrom(this.http.get<Cart>(this.cartUrl(customer)));
  }

  add(customer: string, productId: number) {
    return firstValueFrom(this.http.post<CartItem>(`${this.cartUrl(customer)}/items`, { productId, quantity: 1 }));
  }

  update(customer: string, productId: number, quantity: number) {
    return firstValueFrom(this.http.put<CartItem>(`${this.cartUrl(customer)}/items/${productId}`, { quantity }));
  }

  remove(customer: string, productId: number) {
    return firstValueFrom(this.http.delete<void>(`${this.cartUrl(customer)}/items/${productId}`));
  }

  clear(customer: string) {
    return firstValueFrom(this.http.delete<void>(`${this.cartUrl(customer)}/items`));
  }

  checkout(customer: string, key: string) {
    return firstValueFrom(this.http.post<Receipt>(`${this.cartUrl(customer)}/checkout`, null, {
      context: new HttpContext().set(checkoutKey, key),
    }).pipe(timeout(30_000)));
  }

  private cartUrl(customer: string) {
    return `${this.url}/carts/${encodeURIComponent(customer)}`;
  }
}
