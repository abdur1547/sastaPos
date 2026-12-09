import { provideHttpClient, withInterceptors } from "@angular/common/http";
import {
  ApplicationConfig,
  ErrorHandler,
  inject,
  provideAppInitializer,
  provideZonelessChangeDetection,
} from "@angular/core";
import { provideRouter } from "@angular/router";

import { routes } from "./app.routes";
import { AuthService } from "./core/auth/auth.service";
import { authTokenInterceptor } from "./core/auth/auth-token.interceptor";
import { DEV_TOOLS_PROVIDERS } from "./core/dev/dev-tools.providers";
import { GlobalErrorHandler } from "./core/error/global-error-handler";
import { PowerSyncService } from "./core/powersync/powersync.service";

export const appConfig: ApplicationConfig = {
  providers: [
    provideZonelessChangeDetection(),
    provideRouter(routes),
    provideHttpClient(withInterceptors([authTokenInterceptor])),
    { provide: ErrorHandler, useClass: GlobalErrorHandler },
    provideAppInitializer(() => inject(AuthService).restoreSession()),
    provideAppInitializer(() => inject(PowerSyncService).connect()),
    ...DEV_TOOLS_PROVIDERS,
  ],
};
