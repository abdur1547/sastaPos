import {
  EnvironmentProviders,
  inject,
  provideAppInitializer,
} from "@angular/core";

import { LocalDbSeeder } from "./local-db-seeder";

/**
 * Development-only providers. Production builds swap this file for
 * `dev-tools.providers.prod.ts` (see angular.json), so nothing here ships.
 */
export const DEV_TOOLS_PROVIDERS: EnvironmentProviders[] = [
  provideAppInitializer(() => {
    // Temporary: run `await seedLocalDb()` / `await clearLocalSeed()` in the devtools console.
    const seeder = inject(LocalDbSeeder);
    Object.assign(globalThis, {
      seedLocalDb: () => seeder.seed(),
      clearLocalSeed: () => seeder.clear(),
    });
  }),
];
