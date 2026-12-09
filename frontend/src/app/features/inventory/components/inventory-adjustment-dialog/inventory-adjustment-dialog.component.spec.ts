import { ComponentFixture, TestBed } from "@angular/core/testing";
import { MAT_DIALOG_DATA, MatDialogRef } from "@angular/material/dialog";
import { provideNoopAnimations } from "@angular/platform-browser/animations";

import { ProductOption } from "../../models/inventory.model";
import {
  AdjustmentDialogData,
  InventoryAdjustmentDialogComponent,
} from "./inventory-adjustment-dialog.component";

const product: ProductOption = {
  id: "p1",
  name: "Test Product",
  sku: null,
  barcode: null,
  stockQuantity: "10.00",
  unitCode: "PCS",
  allowsFraction: false,
  averageCost: "100.00",
  inventoryValue: "1000.00",
  costStatus: "KNOWN",
};

describe("InventoryAdjustmentDialogComponent", () => {
  let fixture: ComponentFixture<InventoryAdjustmentDialogComponent>;
  let component: InventoryAdjustmentDialogComponent;
  let close: jest.Mock;

  // Protected members are reached through this view in tests only.
  const view = () =>
    component as unknown as {
      form: InventoryAdjustmentDialogComponent["form"];
      reasonOptions: () => readonly { value: string }[];
      preview: () => { newQty: number; hasInsufficientStock: boolean } | null;
      submit: () => void;
    };

  beforeEach(() => {
    close = jest.fn();
    const data: AdjustmentDialogData = {
      products: [product],
      preselectedProductId: "p1",
    };
    TestBed.configureTestingModule({
      imports: [InventoryAdjustmentDialogComponent],
      providers: [
        provideNoopAnimations(),
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MatDialogRef, useValue: { close } },
      ],
    });
    fixture = TestBed.createComponent(InventoryAdjustmentDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it("defaults to adding stock as a restock", () => {
    expect(view().form.controls.reason.value).toBe("RESTOCK");
    expect(view().reasonOptions().map((o) => o.value)).toContain("RESTOCK");
  });

  it("swaps reasons when the action changes", () => {
    view().form.controls.type.setValue("ADJUSTMENT_OUT");

    const reasons = view().reasonOptions().map((o) => o.value);
    expect(reasons).not.toContain("RESTOCK");
    expect(reasons).toContain("DAMAGE");
    expect(view().form.controls.reason.value).toBe("STOCKTAKE");
  });

  it("updates the preview as the quantity is typed", () => {
    expect(view().preview()).toBeNull();

    view().form.controls.quantity.setValue("5");
    expect(view().preview()?.newQty).toBe(15);

    view().form.controls.type.setValue("ADJUSTMENT_OUT");
    view().form.controls.quantity.setValue("12");
    expect(view().preview()?.hasInsufficientStock).toBe(true);
  });

  it("closes with a restock adjustment", () => {
    view().form.patchValue({
      quantity: "5",
      unitCost: "120",
      description: "Supplier delivery",
    });

    view().submit();

    expect(close).toHaveBeenCalledWith({
      productId: "p1",
      type: "ADJUSTMENT_IN",
      quantity: "5",
      reason: "RESTOCK",
      unitCost: "120",
      description: "Supplier delivery",
    });
  });
});
