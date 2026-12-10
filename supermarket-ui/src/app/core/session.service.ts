import { HttpClient } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../environments/environment';
import { getCheckoutKey } from './checkout-key';

interface Session {
  customerId: string | null;
  admin: boolean;
}

@Injectable({ providedIn: 'root' })
export class SessionService {
  private readonly http = inject(HttpClient);
  private readonly current = signal<Session>({ customerId: null, admin: false });
  readonly session = this.current.asReadonly();
  readonly error = signal('');
  readonly shared = environment.shared;

  async load(): Promise<void> {
    if (!this.shared) {
      const customerId = getCheckoutKey(localStorage, 'supermarket-customer', () => crypto.randomUUID());
      this.current.set({ customerId, admin: true });
      return;
    }
    try {
      this.current.set(await firstValueFrom(
        this.http.get<Session>(`${environment.apiUrl}/session`, { timeout: 5000 }),
      ));
    } catch {
      this.error.set('Could not load your session. Reload the page to try again.');
    }
  }

  async signOut(): Promise<void> {
    try {
      await firstValueFrom(this.http.post('/logout', null, { responseType: 'text' }));
      window.location.assign('/');
    } catch {
      this.error.set('Could not sign out. Reload the page to check your session.');
    }
  }
}
