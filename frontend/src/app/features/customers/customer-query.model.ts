import { Customer } from "./customer.model";

export type CustomerStatusFilter = "ACTIVE" | "INACTIVE" | "ALL";
export type BalanceFilter = "ANY" | "OWES" | "CREDIT" | "SETTLED";
export type CustomerSortField =
  "name" | "phoneNumber" | "ntn" | "accountBalance" | "status" | "lastUpdated";
export type SortDirection = "asc" | "desc";

export interface CustomerFilters {
  readonly search: string;
  readonly status: CustomerStatusFilter;
  /** OWES: customer owes the store; CREDIT: the store owes the customer. */
  readonly balance: BalanceFilter;
}

export interface CustomerSort {
  readonly field: CustomerSortField;
  readonly direction: SortDirection;
}

export const DEFAULT_CUSTOMER_FILTERS: CustomerFilters = {
  search: "",
  status: "ACTIVE",
  balance: "ANY",
};

export const DEFAULT_CUSTOMER_SORT: CustomerSort = {
  field: "name",
  direction: "asc",
};

export const DEFAULT_PAGE_SIZE = 25;
export const PAGE_SIZE_OPTIONS = [10, 25, 50, 100] as const;

export type CustomerListItem = Customer;

export interface CustomerPage {
  readonly items: readonly CustomerListItem[];
  readonly total: number;
}

export interface CustomerPageRequest {
  readonly pageIndex: number;
  readonly pageSize: number;
}
