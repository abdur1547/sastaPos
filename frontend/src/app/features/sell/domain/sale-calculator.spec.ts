import {
  allocateDiscount,
  computeTotals,
  includedTax,
  previewTotals,
} from "./sale-calculator";
import { SellProduct } from "../models/sell.model";
import { SaleRequest } from "../models/sale.model";
import { SaleValidationError } from "../sell.errors";

const product = (overrides: Partial<SellProduct> = {}): SellProduct => ({
  id: "p1",
  name: "Widget",
  sku: null,
  barcode: null,
  unitPrice: "118.00",
  stockQuantity: "10.00",
  allowsFraction: false,
  unitName: "pcs",
  taxClassification: "STANDARD_RATED",
  taxRate: "18.0000",
  ...overrides,
});

function request(
  items: readonly { productId: string; quantity: string; itemTotal: string }[],
  discount = "0.00",
  total = "0.00",
): SaleRequest {
  return {
    saleId: null,
    saleType: "DEBIT",
    customerId: null,
    discount,
    saleStatus: "COMPLETED",
    description: null,
    saleItems: items,
    payments: [],
    totalItems: items.length,
    totalPrice: total,
    totalPaidPrice: "0.00",
  };
}

// Same cases as the backend's PakistanTaxEngineTest "One tax treatment per product".
describe("sale calculator (tax-inclusive shelf prices)", () => {
  it("takes the 18% sales tax out of the shelf price", () => {
    const totals = previewTotals(
      [{ product: product({ unitPrice: "1180.00" }), quantity: 1 }],
      "0",
    );
    expect(totals.subtotal).toBe("1180.00");
    expect(totals.taxable).toBe("1000.00");
    expect(totals.tax).toBe("180.00");
    expect(totals.total).toBe("1180.00");
  });

  it("splits the discount before working out the tax", () => {
    const totals = previewTotals(
      [{ product: product({ unitPrice: "1180.00" }), quantity: 1 }],
      "118",
    );
    expect(totals.taxable).toBe("900.00");
    expect(totals.tax).toBe("162.00");
    expect(totals.total).toBe("1062.00");
  });

  it("taxes 3rd Schedule goods on the printed retail price, even when sold for less", () => {
    const totals = previewTotals(
      [
        {
          product: product({
            unitPrice: "110.00",
            taxClassification: "THIRD_SCHEDULE",
            retailPrice: "120.00",
          }),
          quantity: 1,
        },
      ],
      "0",
    );
    expect(totals.tax).toBe("18.31");
    expect(totals.taxable).toBe("91.69");
    expect(totals.total).toBe("110.00");
    expect(totals.lines[0].retailValue).toBe("120.00");
  });

  it("uses the reduced rate of the product", () => {
    const totals = previewTotals(
      [
        {
          product: product({
            unitPrice: "110.00",
            taxClassification: "REDUCED_RATED",
            taxRate: "10.0000",
          }),
          quantity: 1,
        },
      ],
      "0",
    );
    expect(totals.taxable).toBe("100.00");
    expect(totals.tax).toBe("10.00");
  });

  it.each(["EXEMPT", "ZERO_RATED"] as const)(
    "charges no tax on %s goods",
    (taxClassification) => {
      const totals = previewTotals(
        [
          {
            product: product({
              unitPrice: "250.00",
              taxClassification,
              taxRate: "0.0000",
            }),
            quantity: 2,
          },
        ],
        "0",
      );
      expect(totals.tax).toBe("0.00");
      expect(totals.taxable).toBe("500.00");
      expect(totals.total).toBe("500.00");
    },
  );

  it("each line's values add up to the invoice", () => {
    const totals = previewTotals(
      [
        { product: product({ id: "a", unitPrice: "100.00" }), quantity: 1 },
        { product: product({ id: "b", unitPrice: "200.00" }), quantity: 1 },
        { product: product({ id: "c", unitPrice: "300.00" }), quantity: 1 },
      ],
      "10",
    );
    expect(totals.lines.map((line) => line.discount)).toEqual([
      "1.66",
      "3.33",
      "5.01",
    ]);
    const sum = totals.lines.reduce(
      (total, line) => total + Number(line.taxable) + Number(line.tax),
      0,
    );
    expect(sum.toFixed(2)).toBe(totals.total);
    expect(totals.total).toBe("590.00");
  });

  it("includedTax rounds half up like the backend", () => {
    expect(includedTax(11800n, 180000n)).toBe(1800n);
    expect(includedTax(100n, 0n)).toBe(0n);
  });

  it("allocateDiscount puts the remainder on the last line", () => {
    expect(allocateDiscount([10000n, 20000n, 30000n], 1000n)).toEqual([
      166n,
      333n,
      501n,
    ]);
    expect(allocateDiscount([100n], 0n)).toEqual([0n]);
  });

  describe("computeTotals", () => {
    it("checks the line total against shelf price x quantity", () => {
      const p = product();
      const products = new Map([[p.id, p]]);
      const totals = computeTotals(
        request([{ productId: p.id, quantity: "2", itemTotal: "236.00" }]),
        products,
      );
      expect(totals.total).toBe("236.00");
      expect(() =>
        computeTotals(
          request([{ productId: p.id, quantity: "2", itemTotal: "200.00" }]),
          products,
        ),
      ).toThrow(SaleValidationError);
    });

    it("rejects a 3rd Schedule product without a printed retail price", () => {
      const p = product({
        taxClassification: "THIRD_SCHEDULE",
        retailPrice: null,
      });
      expect(() =>
        computeTotals(
          request([{ productId: p.id, quantity: "1", itemTotal: "118.00" }]),
          new Map([[p.id, p]]),
        ),
      ).toThrow(/printed retail price/);
    });

    it("rejects a discount that leaves less than the tax on the printed price", () => {
      const p = product({
        unitPrice: "20.00",
        taxClassification: "THIRD_SCHEDULE",
        retailPrice: "118.00",
      });
      expect(() =>
        computeTotals(
          request(
            [{ productId: p.id, quantity: "1", itemTotal: "20.00" }],
            "5.00",
          ),
          new Map([[p.id, p]]),
        ),
      ).toThrow(/Discount/);
    });
  });
});
