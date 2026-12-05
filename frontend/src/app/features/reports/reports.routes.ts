import { inject } from "@angular/core";
import { CanActivateFn, Router, Routes } from "@angular/router";
import { map } from "rxjs";


import { AnnexureAPage } from "./pages/annexure-a/annexure-a.page";
import { AnnexureCPage } from "./pages/annexure-c/annexure-c.page";
import { TaxSummaryPage } from "./pages/tax-summary/tax-summary.page";
import { WithholdingStatementPage } from "./pages/withholding-statement/withholding-statement.page";
import { InventoryPage } from "../inventory/pages/inventory/inventory.page";
import { FbrRegistrationService } from "../store/fbr-registration.service";

/** FBR tax reports exist only for stores registered with FBR. */
export const fbrRegisteredGuard: CanActivateFn = () => {
  const router = inject(Router);
  return inject(FbrRegistrationService)
    .whenKnown()
    .pipe(map((registered) => registered || router.createUrlTree(["/sell"])));
};


export const REPORT_ROUTES: Routes = [
  { path: "", pathMatch: "full", redirectTo: "/sales" },
  { path: "sales", redirectTo: "/sales" },
  {
    path: "inventory",
    component: InventoryPage,
    title: "Inventory & Stocktake Reports | Counter",
  },
  {
    path: "stocktake-audit",
    redirectTo: () => "/reports/inventory?view=audit",
    pathMatch: "full",
  },
  {
    path: "annexure-c",
    canActivate: [fbrRegisteredGuard],
    component: AnnexureCPage,
    title: "FBR Annexure C — Sales Tax Register | Counter",
  },
  {
    path: "tax-summary",
    canActivate: [fbrRegisteredGuard],
    component: TaxSummaryPage,
    title: "Monthly Tax Return Summary (Sec 8B) | Counter",
  },
  {
    path: "withholding-statement",
    canActivate: [fbrRegisteredGuard],
    component: WithholdingStatementPage,
    title: "Withholding Tax Statement | Counter",
  },
  {
    path: "annexure-a",
    canActivate: [fbrRegisteredGuard],
    component: AnnexureAPage,
    title: "FBR Annexure A — Purchase Tax Register | Counter",
  },
];
