import { Component, ElementRef, inject, viewChild } from '@angular/core';
import { CartStore } from '../../core/cart.store';
import { formatInr, paise } from '../../core/money';

@Component({
  selector: 'app-cart-drawer',
  templateUrl: './cart-drawer.component.html',
})
export class CartDrawerComponent {
  protected readonly cart = inject(CartStore);
  protected readonly format = formatInr;
  protected readonly paise = paise;
  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  open(): void {
    this.dialog().nativeElement.showModal();
    void this.cart.reload();
  }

  protected close(): void {
    this.dialog().nativeElement.close();
  }

  protected backdrop(event: MouseEvent): void {
    if (event.target === this.dialog().nativeElement) this.close();
  }
}
