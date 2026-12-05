import { Injectable, computed, inject } from "@angular/core";
import { toObservable, toSignal } from "@angular/core/rxjs-interop";
import {
  Observable,
  distinctUntilChanged,
  filter,
  map,
  of,
  switchMap,
  take,
} from "rxjs";

import { AuthService } from "../../core/auth/auth.service";
import { DatabaseService } from "../../core/database/database.service";

/**
 * Whether the signed-in store is registered with FBR, read live from the synced `stores` row so it
 * works offline. A store becomes registered when it completes FBR activation and stays registered
 * even while live reporting to FBR is paused. FBR-only UI (tax reports, tax collected, mandatory
 * product tax categories) is shown only for registered stores.
 */
@Injectable({ providedIn: "root" })
export class FbrRegistrationService {
  private readonly database = inject(DatabaseService);
  private readonly auth = inject(AuthService);

  private readonly storeId = computed(() => this.auth.user()?.storeId ?? null);

  /** `null` until the first read completes; a missing store row counts as not registered. */
  private readonly state = toSignal(
    toObservable(this.storeId).pipe(
      switchMap((storeId) =>
        storeId ? this.watchRegistered(storeId) : of(false),
      ),
      distinctUntilChanged(),
    ),
    { initialValue: null },
  );

  private readonly state$ = toObservable(this.state);

  /** True only when the store is known to be FBR registered. */
  readonly registered = computed(() => this.state() === true);

  /** Resolves with the registration once it has been read (for route guards). */
  whenKnown(): Observable<boolean> {
    return this.state$.pipe(
      filter((value): value is boolean => value !== null),
      take(1),
    );
  }

  private watchRegistered(storeId: string): Observable<boolean> {
    return this.database
      .watch("SELECT fbr_registered FROM stores WHERE id = ?", [storeId])
      .pipe(map((rows) => Number(rows[0]?.["fbr_registered"] ?? 0) === 1));
  }
}
