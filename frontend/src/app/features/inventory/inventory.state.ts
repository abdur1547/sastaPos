import { Injectable, signal } from "@angular/core";

import {
  DEFAULT_INVENTORY_FILTERS,
  InventoryFilters,
  InventorySort,
} from "./models/inventory.model";

export { DEFAULT_INVENTORY_FILTERS };

export const DEFAULT_INVENTORY_SORT: InventorySort = {
  field: "occurredAt",
  direction: "desc",
};

@Injectable({ providedIn: "root" })
export class InventoryState {
  readonly filters = signal<InventoryFilters>(DEFAULT_INVENTORY_FILTERS);
  readonly sort = signal<InventorySort>(DEFAULT_INVENTORY_SORT);
  readonly pageIndex = signal(0);
  readonly pageSize = signal(20);
}
