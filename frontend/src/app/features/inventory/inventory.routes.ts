import { Routes } from '@angular/router';

import { InventoryPage } from './pages/inventory/inventory.page';

export const INVENTORY_ROUTES: Routes = [
  { path: '', component: InventoryPage, title: 'Inventory | Counter' },
];

