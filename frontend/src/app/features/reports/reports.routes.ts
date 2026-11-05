import { Routes } from "@angular/router";

export const REPORT_ROUTES: Routes = [
  { path: "", pathMatch: "full", redirectTo: "/sales" },
  { path: "sales", redirectTo: "/sales" },
];

