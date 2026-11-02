import { Routes } from "@angular/router";

export const FBR_ROUTES: Routes = [
  {
    path: "onboarding",
    title: "FBR Onboarding | Counter",
    loadComponent: () =>
      import("./pages/fbr-onboarding/fbr-onboarding.page").then(
        (m) => m.FbrOnboardingPage,
      ),
  },
  {
    path: "",
    pathMatch: "full",
    redirectTo: "onboarding",
  },
];

