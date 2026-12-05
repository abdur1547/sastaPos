import { AuthenticatedUser } from "../../core/auth/auth.model";

/** Contracts from the backend Store OpenAPI schemas and SQLite PowerSync schema. */
export type StoreStatus = "ACTIVE" | "INACTIVE";

export interface StoreSettings {
  readonly id: string;
  readonly invoicePrefix: string | null;
  readonly invoiceNumberStart: number;
  readonly nextInvoiceNumber: number;
  readonly receiptFooter: string | null;
  readonly dateCreated?: string;
  readonly lastUpdated?: string;
}

/** Stored in business_settings and linked by stores.store_settings_id. */
export interface BusinessSettings {
  readonly id: string;
  readonly invoicePrefix: string;
  readonly invoiceNumberStart: number;
  readonly nextInvoiceNumber: number;
  readonly receiptFooter: string;
  readonly dateCreated: string;
  readonly lastUpdated: string;
}

export interface Store {
  readonly id: string;
  readonly name: string;
  /** Null when the store is not registered with FBR. */
  readonly ntn: string | null;
  readonly address: string | null;
  readonly currencyCode: string | null;
  readonly timezone: string | null;
  readonly status: StoreStatus;
  readonly salesTaxRegistrationStatus?: string | null;
  readonly strn?: string | null;
  readonly sellerProvinceCode?: string | null;
  /** True once the store completed FBR activation, even while reporting is paused. */
  readonly fbrRegistered?: boolean;
  readonly storeSettings?: StoreSettings;
  readonly storeSettingsId?: string;
  readonly dateCreated?: string;
  readonly lastUpdated?: string;
}

export interface UpdateStoreRequest {
  readonly name?: string;
  readonly ntn?: string;
  readonly address?: string;
  readonly currencyCode?: string;
  readonly timezone?: string;
  readonly status?: StoreStatus;
  readonly salesTaxRegistrationStatus?: string;
  readonly strn?: string;
  readonly sellerProvinceCode?: string;
}

export interface CreateStoreRequest {
  readonly name: string;
  /** Optional: a store may not be registered with FBR. */
  readonly ntn?: string;
  readonly address?: string;
  readonly currencyCode?: string;
  readonly timezone?: string;
}

export interface CreateStoreResponse {
  readonly store: Store;
  readonly user: AuthenticatedUser;
  readonly accessToken?: string;
  readonly expiresIn?: number;
}

export interface UpdateStoreSettingsRequest {
  readonly invoicePrefix?: string;
  readonly invoiceNumberStart?: number;
  readonly receiptFooter?: string;
}
