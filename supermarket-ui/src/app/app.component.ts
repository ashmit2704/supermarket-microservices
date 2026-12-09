import { Component, DestroyRef, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { CartStore } from './core/cart.store';
import { CartDrawerComponent } from './features/cart/cart-drawer.component';

@Component({
  selector: 'app-root',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, CartDrawerComponent],
  template: `
    <header class="main-header">
      <div class="header-inner">
        <a routerLink="/" class="wordmark">SuperMarket<span>.</span></a>
        <nav aria-label="Main navigation">
          <a routerLink="/" routerLinkActive="current" [routerLinkActiveOptions]="{ exact: true }" ariaCurrentWhenActive="page">Shop</a>
          <a routerLink="/admin" routerLinkActive="current" ariaCurrentWhenActive="page">Admin</a>
        </nav>
        <button class="cart-trigger primary" type="button" (click)="drawer.open()" aria-haspopup="dialog">Cart <span>{{ cart.count() }}</span></button>
      </div>
    </header>
    <router-outlet />
    <app-cart-drawer #drawer />
  `,
})
export class AppComponent {
  protected readonly cart = inject(CartStore);

  constructor() {
    const refresh = () => {
      if (!document.hidden && !this.cart.busy() && !this.cart.refreshing()) void this.cart.reload();
    };
    refresh();
    const timer = window.setInterval(refresh, 5000);
    window.addEventListener('focus', refresh);
    inject(DestroyRef).onDestroy(() => {
      window.clearInterval(timer);
      window.removeEventListener('focus', refresh);
    });
  }
}
