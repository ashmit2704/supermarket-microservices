import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { bootstrapApplication } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { AppComponent } from './app/app.component';
import { checkoutInterceptor } from './app/core/api.service';
import { CatalogComponent } from './app/features/catalog/catalog.component';

bootstrapApplication(AppComponent, {
  providers: [
    provideHttpClient(withInterceptors([checkoutInterceptor])),
    provideRouter([
      { path: '', component: CatalogComponent },
      { path: 'admin', loadComponent: () => import('./app/features/inventory/inventory.component').then(m => m.InventoryComponent) },
      { path: '**', redirectTo: '' },
    ]),
  ],
}).catch(console.error);
