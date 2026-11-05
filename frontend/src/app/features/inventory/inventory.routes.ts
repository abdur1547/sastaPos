import { Routes } from "@angular/router";

import { InventoryPage } from "./pages/inventory/inventory.page";
import { StocktakeAuditPage } from "./pages/stocktake-audit/stocktake-audit.page";

export const INVENTORY_ROUTES: Routes = [
  {
    path: "",
    component: InventoryPage,
    title: "Inventory Movement & Valuation Report | Counter",
  },
  {
    path: "stocktake-audit",
    component: StocktakeAuditPage,
    title: "Stocktake & Cost Adjustment Audit Report | Counter",
  },
];
