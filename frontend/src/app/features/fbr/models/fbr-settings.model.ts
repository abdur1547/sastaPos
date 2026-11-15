export type FbrRegistrationStatus = "UNREGISTERED" | "REGISTERED";
export type FbrOnboardingStatus =
  "NOT_STARTED" | "IN_PROGRESS" | "COMPLETED" | "ACTIVATED";

export interface StoreFbrSettings {
  readonly id: string;
  readonly storeId: string;
  readonly registrationStatus: FbrRegistrationStatus;
  readonly reportingEnabled: boolean;
  readonly environment: string;
  readonly integrationProvider: string;
  readonly businessActivity: string | null;
  readonly sector: string | null;
  readonly onboardingStatus: FbrOnboardingStatus;
  readonly onboardingStep: number;
  readonly assignedScenarioIds: string | null;
  readonly sellerProvinceCode: string;
  readonly defaultSaleTypeId: string | null;
  readonly defaultCustomerId: string | null;
  readonly configVersion: number;
  readonly dispatchGeneration: number;
  readonly lastDisableConfigVersion: number | null;
  readonly readinessChecksJson: string | null;
  readonly createdAt: string;
  readonly updatedAt: string;
}

export interface UpdateStoreFbrSettingsRequest {
  readonly expectedVersion?: number;
  readonly reportingEnabled?: boolean;
  readonly registrationStatus?: string;
  readonly environment?: string;
  readonly businessActivity?: string;
  readonly sector?: string;
  readonly onboardingStatus?: string;
  readonly onboardingStep?: number;
  readonly assignedScenarioIds?: string;
  readonly sellerProvinceCode?: string;
  readonly defaultSaleTypeId?: string;
  readonly defaultCustomerId?: string;
}

export interface FbrReadiness {
  readonly legalDetailsComplete: boolean;
  readonly profileSelected: boolean;
  readonly catalogMapped: boolean;
  readonly buyerCaptureReady: boolean;
  readonly credentialBound: boolean;
  readonly environment: string;
  readonly overallReady: boolean;
  readonly actionableItems: readonly string[];
}

export interface BindFbrCredentialRequest {
  readonly bearerToken: string;
  readonly environment?: string;
  readonly expiresAt?: string;
}

export interface FbrCredentialBindingInfo {
  readonly id: string;
  readonly storeId: string;
  readonly taxpayerIdentity: string;
  readonly environment: string;
  readonly active: boolean;
  readonly expiresAt?: string | null;
  readonly createdAt: string;
}
