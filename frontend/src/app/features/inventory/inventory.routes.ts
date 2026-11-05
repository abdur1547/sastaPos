import { Routes } from "@angular/router";

import { InventoryPage } from "./pages/inventory/inventory.page";

export const INVENTORY_ROUTES: Routes = [
  {
    path: "",
    component: InventoryPage,
    title: "Inventory & Stocktake Reports | Counter",
  },
  {
    path: "stocktake-audit",
    redirectTo: () => "/inventory?view=audit",
    pathMatch: "full",
  },
];
