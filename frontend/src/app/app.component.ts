import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { CdkScrollable } from '@angular/cdk/scrolling';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from './core/auth/auth.service';
import { OnboardingProgressService } from './core/onboarding/onboarding-progress.service';
import { environment } from '../environments/environment';
import { OnlineIndicatorComponent } from './shared/components/online-indicator/online-indicator.component';

@Component({
  selector: 'app-root',
  imports: [
    CdkScrollable,
    MatButtonModule,
    MatIconModule,
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    OnlineIndicatorComponent,
  ],
  templateUrl: './app.component.html',
  styleUrl: './app.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AppComponent {
  protected readonly development = !environment.production;
  protected readonly auth = inject(AuthService);
  protected readonly onboarding = inject(OnboardingProgressService);
  protected readonly initial = computed(() => this.auth.user()?.name.trim().charAt(0).toUpperCase() ?? '');

  protected readonly expandedCategories = signal<Set<string>>(new Set());

  protected toggleCategory(categoryId: string): void {
    this.expandedCategories.update((current) => {
      const next = new Set(current);
      if (next.has(categoryId)) {
        next.delete(categoryId);
      } else {
        next.add(categoryId);
      }
      return next;
    });
  }

  protected isCategoryExpanded(categoryId: string): boolean {
    return this.expandedCategories().has(categoryId);
  }

  protected signOut(): Promise<void> {
    return this.auth.logout();
  }
}
