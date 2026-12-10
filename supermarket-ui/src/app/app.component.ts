import { Component, DestroyRef, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { CartStore } from './core/cart.store';
import { SessionService } from './core/session.service';
import { CartDrawerComponent } from './features/cart/cart-drawer.component';

@Component({
  selector: 'app-root',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, CartDrawerComponent],
  template: `
    <header class="main-header">
      <div class="header-inner" [class.shared-header]="session.shared">
        <a routerLink="/" class="wordmark">SuperMarket<span>.</span></a>
        <nav aria-label="Main navigation">
          <a routerLink="/" routerLinkActive="current" [routerLinkActiveOptions]="{ exact: true }" ariaCurrentWhenActive="page">Shop</a>
          @if (session.session().admin) {
            <a routerLink="/admin" routerLinkActive="current" ariaCurrentWhenActive="page">Admin</a>
          }
        </nav>
        @if (session.session().customerId) {
          <button class="cart-trigger primary" type="button" (click)="drawer.open()" aria-haspopup="dialog">Cart <span>{{ cart.count() }}</span></button>
          @if (session.shared) {
            <button type="button" (click)="session.signOut()">Sign out</button>
          }
        } @else if (session.shared) {
          <a href="/oauth2/authorization/supermarket">Sign in</a>
        }
      </div>
    </header>
    @if (session.error()) { <p role="alert">{{ session.error() }}</p> }
    <router-outlet />
    <app-cart-drawer #drawer />
  `,
})
export class AppComponent {
  protected readonly cart = inject(CartStore);
  protected readonly session = inject(SessionService);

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
