import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { inject, provideAppInitializer } from '@angular/core';
import { bootstrapApplication } from '@angular/platform-browser';
import { provideRouter, Router } from '@angular/router';
import { AppComponent } from './app/app.component';
import { checkoutInterceptor } from './app/core/api.service';
import { SessionService } from './app/core/session.service';
import { CatalogComponent } from './app/features/catalog/catalog.component';

bootstrapApplication(AppComponent, {
  providers: [
    provideHttpClient(withInterceptors([checkoutInterceptor])),
    provideAppInitializer(() => inject(SessionService).load()),
    provideRouter([
      { path: '', component: CatalogComponent },
      {
        path: 'admin',
        canActivate: [() => inject(SessionService).session().admin || inject(Router).createUrlTree(['/'])],
        loadComponent: () => import('./app/features/inventory/inventory.component').then(m => m.InventoryComponent),
      },
      { path: '**', redirectTo: '' },
    ]),
  ],
}).catch(console.error);
