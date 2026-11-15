import { Injectable } from "@angular/core";
import { Observable } from "rxjs";

import { BaseApiService } from "../../../core/http/base-api.service";
import {
  BindFbrCredentialRequest,
  FbrCredentialBindingInfo,
  FbrReadiness,
  StoreFbrSettings,
  UpdateStoreFbrSettingsRequest,
} from "../models/fbr-settings.model";

@Injectable({ providedIn: "root" })
export class FbrSettingsApiService extends BaseApiService {
  getSettings(): Observable<StoreFbrSettings> {
    return this.get<StoreFbrSettings>("/api/store/fbr-settings");
  }

  updateSettings(
    request: UpdateStoreFbrSettingsRequest,
  ): Observable<StoreFbrSettings> {
    return this.patch<StoreFbrSettings, UpdateStoreFbrSettingsRequest>(
      "/api/store/fbr-settings",
      request,
    );
  }

  getReadiness(): Observable<FbrReadiness> {
    return this.get<FbrReadiness>("/api/store/fbr-readiness");
  }

  bindCredential(
    request: BindFbrCredentialRequest,
  ): Observable<FbrCredentialBindingInfo> {
    return this.post<FbrCredentialBindingInfo, BindFbrCredentialRequest>(
      "/api/store/fbr-credentials",
      request,
    );
  }
}
