package com.sastapos.sasta_pos.sale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sastapos.sasta_pos.customer.AtlStatus;
import com.sastapos.sasta_pos.customer.BuyerType;
import com.sastapos.sasta_pos.customer.Customer;
import com.sastapos.sasta_pos.product.FedCalculationType;
import com.sastapos.sasta_pos.product.Product;
import com.sastapos.sasta_pos.product.TaxBasis;
import com.sastapos.sasta_pos.product.TaxClassification;
import com.sastapos.sasta_pos.sale.SaleCalculator.CalculationItem;
import com.sastapos.sasta_pos.sale.SaleCalculator.Totals;
import com.sastapos.sasta_pos.sale.dto.CalculateSaleItemRequestDTO;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.store.TaxpayerCategory;
import com.sastapos.sasta_pos.tax_category.TaxCategory;
import com.sastapos.sasta_pos.util.BadRequestException;
import com.sastapos.sasta_pos.vendor.TaxRegistrationStatus;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class PakistanTaxEngineTest {

    private Store registeredStore;
    private Store unregisteredStore;
    private Customer registeredCustomer;
    private Customer unregisteredCustomer;

    @BeforeEach
    void setUp() {
        registeredStore = new Store();
        registeredStore.setId(UUID.randomUUID());
        registeredStore.setSalesTaxRegistrationStatus(TaxRegistrationStatus.REGISTERED);
        registeredStore.setStrn("1234567890123");
        registeredStore.setTaxpayerCategory(TaxpayerCategory.COMPANY);

        unregisteredStore = new Store();
        unregisteredStore.setId(UUID.randomUUID());
        unregisteredStore.setSalesTaxRegistrationStatus(TaxRegistrationStatus.UNREGISTERED);
        unregisteredStore.setTaxpayerCategory(TaxpayerCategory.INDIVIDUAL);

        registeredCustomer = new Customer();
        registeredCustomer.setId(UUID.randomUUID());
        registeredCustomer.setName("Registered Wholesaler");
        registeredCustomer.setSalesTaxRegistrationStatus(TaxRegistrationStatus.REGISTERED);
        registeredCustomer.setStrn("9876543210987");
        registeredCustomer.setBuyerType(BuyerType.BUSINESS);
        registeredCustomer.setAtlStatus(AtlStatus.ACTIVE);
        registeredCustomer.setIsWithholdingAgent(false);

        unregisteredCustomer = new Customer();
        unregisteredCustomer.setId(UUID.randomUUID());
        unregisteredCustomer.setName("Unregistered Retailer");
        unregisteredCustomer.setSalesTaxRegistrationStatus(TaxRegistrationStatus.UNREGISTERED);
        unregisteredCustomer.setBuyerType(BuyerType.BUSINESS);
        unregisteredCustomer.setAtlStatus(AtlStatus.INACTIVE);
        unregisteredCustomer.setIsWithholdingAgent(false);
    }

    private Product createProduct(String name, BigDecimal price, Double taxRate, TaxBasis basis, BigDecimal retailPrice) {
        final Product p = new Product();
        p.setId(UUID.randomUUID());
        p.setName(name);
        p.setSku("SKU-" + name);
        p.setPctCode("1006.3010");
        p.setUnitPrice(price);
        p.setStockQuantity(new BigDecimal("1000.00"));
        p.setTaxBasis(basis != null ? basis : TaxBasis.TRANSACTION_VALUE);
        p.setRetailPrice(retailPrice);
        p.setTaxClassification(basis == TaxBasis.RETAIL_PRICE ? TaxClassification.THIRD_SCHEDULE : TaxClassification.STANDARD_RATED);

        final com.sastapos.sasta_pos.units_of_measure.UnitsOfMeasure uom = new com.sastapos.sasta_pos.units_of_measure.UnitsOfMeasure();
        uom.setId(UUID.randomUUID());
        uom.setName("Pieces");
        uom.setCode("PCS");
        uom.setAllowsFraction(true);
        uom.setIsActive(true);
        p.setUnitsOfMeasure(uom);

        if (taxRate != null) {
            final TaxCategory tc = new TaxCategory();
            tc.setId(UUID.randomUUID());
            tc.setName("Tax " + taxRate);
            tc.setRate(taxRate);
            tc.setTaxType("SALES_TAX");
            tc.setIsExempt(false);
            p.setTaxCategories(Set.of(tc));
        }
        return p;
    }

    private CalculateSaleItemRequestDTO createItem(Product product, BigDecimal quantity, BigDecimal unitPrice, BigDecimal lineDiscount, TaxBasis basis, BigDecimal retailPrice) {
        final CalculateSaleItemRequestDTO item = new CalculateSaleItemRequestDTO();
        item.setProductId(product.getId());
        item.setQuantity(quantity);
        item.setUnitPrice(unitPrice != null ? unitPrice : product.getUnitPrice());
        item.setLineDiscount(lineDiscount);
        item.setTaxBasis(basis);
        item.setRetailPrice(retailPrice);
        return item;
    }

    @Nested
    @DisplayName("1. Price Normalization & Inclusive Derivation")
    class PriceNormalizationTests {

        @Test
        @DisplayName("Tax-inclusive pricing derives exclusive unit price with 4-decimal precision: round(quoted / (1 + r/100), 4)")
        void inclusivePriceNormalizationFourDecimals() {
            // Quoted price Rs 100 with 18% sales tax
            // Exclusive unit price = 100 / 1.18 = 84.745762... -> 84.7458
            // 10 units = 847.458 -> 847.46 lineSubtotal
            final Product product = createProduct("Sugar 1kg", new BigDecimal("100.00"), 18.0, TaxBasis.TRANSACTION_VALUE, null);
            final CalculateSaleItemRequestDTO item = createItem(product, new BigDecimal("10.00"), new BigDecimal("100.00"), null, null, null);

            final Totals totals = SaleCalculator.calculate(TaxPricingMode.TAX_INCLUSIVE, BigDecimal.ZERO,
                    List.of(item), Map.of(product.getId(), product), registeredStore, registeredCustomer);

            assertThat(totals.lines()).hasSize(1);
            final SaleCalculator.Line line = totals.lines().get(0);
            assertThat(line.unitPrice()).isEqualByComparingTo("84.7458");
            assertThat(line.lineSubtotal()).isEqualByComparingTo("847.46");
            assertThat(totals.subtotal()).isEqualByComparingTo("847.46");
            assertThat(totals.taxable()).isEqualByComparingTo("847.46");
            // Tax: 18% of 847.46 = 152.5428 -> 152.54
            assertThat(totals.salesTax()).isEqualByComparingTo("152.54");
            // Total = 847.46 + 152.54 = 1000.00 (matches 10 x 100.00 quoted inclusive!)
            assertThat(totals.total()).isEqualByComparingTo("1000.00");
        }

        @Test
        @DisplayName("Tax-exclusive pricing preserves unit price scale at 2 decimals")
        void exclusivePriceNormalization() {
            final Product product = createProduct("Flour 10kg", new BigDecimal("500.00"), 18.0, TaxBasis.TRANSACTION_VALUE, null);
            final CalculateSaleItemRequestDTO item = createItem(product, new BigDecimal("2.00"), new BigDecimal("500.00"), null, null, null);

            final Totals totals = SaleCalculator.calculate(TaxPricingMode.TAX_EXCLUSIVE, BigDecimal.ZERO,
                    List.of(item), Map.of(product.getId(), product), registeredStore, registeredCustomer);

            assertThat(totals.lines().get(0).unitPrice()).isEqualByComparingTo("500.00");
            assertThat(totals.subtotal()).isEqualByComparingTo("1000.00");
            assertThat(totals.salesTax()).isEqualByComparingTo("180.00");
            assertThat(totals.total()).isEqualByComparingTo("1180.00");
        }

        @Test
        @DisplayName("Zero tax rate keeps unit price unchanged in inclusive mode")
        void zeroTaxInclusivePreservesPrice() {
            final Product product = createProduct("Exempt Rice", new BigDecimal("150.00"), null, TaxBasis.TRANSACTION_VALUE, null);
            final CalculateSaleItemRequestDTO item = createItem(product, new BigDecimal("4.00"), new BigDecimal("150.00"), null, null, null);

            final Totals totals = SaleCalculator.calculate(TaxPricingMode.TAX_INCLUSIVE, BigDecimal.ZERO,
                    List.of(item), Map.of(product.getId(), product), registeredStore, registeredCustomer);

            assertThat(totals.lines().get(0).unitPrice()).isEqualByComparingTo("150.0000");
            assertThat(totals.subtotal()).isEqualByComparingTo("600.00");
            assertThat(totals.salesTax()).isEqualByComparingTo("0.00");
            assertThat(totals.total()).isEqualByComparingTo("600.00");
        }
    }

    @Nested
    @DisplayName("2. Discount Allocation & Remainder Absorption")
    class DiscountAllocationTests {

        @Test
        @DisplayName("Invoice discount is allocated proportionally based on net line value with stable remainder absorption")
        void proportionalDiscountAllocationWithRemainder() {
            // Line 1: 1 unit @ 100.00 = 100.00
            // Line 2: 1 unit @ 200.00 = 200.00
            // Line 3: 1 unit @ 300.00 = 300.00
            // Subtotal = 600.00. Invoice discount = 10.00
            // Line 1 share: 10 * 100 / 600 = 1.666... -> 1.67
            // Line 2 share: 10 * 200 / 600 = 3.333... -> 3.33
            // Line 3 share: 10 * 300 / 600 = 5.000... -> 5.00
            // Sum of shares = 1.67 + 3.33 + 5.00 = 10.00 exact!
            final Product p1 = createProduct("Item 1", new BigDecimal("100.00"), 0.0, TaxBasis.TRANSACTION_VALUE, null);
            final Product p2 = createProduct("Item 2", new BigDecimal("200.00"), 0.0, TaxBasis.TRANSACTION_VALUE, null);
            final Product p3 = createProduct("Item 3", new BigDecimal("300.00"), 0.0, TaxBasis.TRANSACTION_VALUE, null);

            final CalculateSaleItemRequestDTO i1 = createItem(p1, BigDecimal.ONE, new BigDecimal("100.00"), null, null, null);
            final CalculateSaleItemRequestDTO i2 = createItem(p2, BigDecimal.ONE, new BigDecimal("200.00"), null, null, null);
            final CalculateSaleItemRequestDTO i3 = createItem(p3, BigDecimal.ONE, new BigDecimal("300.00"), null, null, null);

            final Map<UUID, Product> products = Map.of(p1.getId(), p1, p2.getId(), p2, p3.getId(), p3);
            final Totals totals = SaleCalculator.calculate(TaxPricingMode.TAX_EXCLUSIVE, new BigDecimal("10.00"),
                    List.of(i1, i2, i3), products, registeredStore, registeredCustomer);

            assertThat(totals.subtotal()).isEqualByComparingTo("600.00");
            assertThat(totals.discount()).isEqualByComparingTo("10.00");
            assertThat(totals.taxable()).isEqualByComparingTo("590.00");

            final BigDecimal d1 = totals.lines().get(0).discountAmount();
            final BigDecimal d2 = totals.lines().get(1).discountAmount();
            final BigDecimal d3 = totals.lines().get(2).discountAmount();

            assertThat(d1.add(d2).add(d3)).isEqualByComparingTo("10.00");
            assertThat(d1).isEqualByComparingTo("1.67");
            assertThat(d2).isEqualByComparingTo("3.33");
            assertThat(d3).isEqualByComparingTo("5.00");
        }

        @Test
        @DisplayName("Rejects invoice discount exceeding subtotal")
        void discountExceedingSubtotalRejected() {
            final Product p = createProduct("Item", new BigDecimal("100.00"), 18.0, TaxBasis.TRANSACTION_VALUE, null);
            final CalculateSaleItemRequestDTO item = createItem(p, BigDecimal.ONE, new BigDecimal("100.00"), null, null, null);

            assertThatThrownBy(() -> SaleCalculator.calculate(TaxPricingMode.TAX_EXCLUSIVE, new BigDecimal("105.00"),
                    List.of(item), Map.of(p.getId(), p), registeredStore, registeredCustomer))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("cannot exceed the subtotal");
        }
    }

    @Nested
    @DisplayName("3. Third Schedule Goods (MRP Tax Base Locking)")
    class ThirdScheduleTests {

        @Test
        @DisplayName("When taxBasis == RETAIL_PRICE, taxBase is locked to retailPrice * quantity regardless of discount")
        void thirdScheduleLocksTaxBaseToRetailPrice() {
            // Wholesale price = 80.00, Retail MRP = 100.00, Qty = 10, Discount = 100.00
            // Subtotal = 800.00, Discount = 100.00, Taxable = 700.00
            // Under Section 3(2)(a), Sales Tax base is locked to 100.00 * 10 = 1000.00!
            // Sales tax = 18% of 1000.00 = 180.00
            // Statutory Total = 700.00 (discounted selling price) + 180.00 = 880.00
            final Product tea = createProduct("Lipton Tea 400g", new BigDecimal("80.00"), 18.0, TaxBasis.RETAIL_PRICE, new BigDecimal("100.00"));
            final CalculateSaleItemRequestDTO item = createItem(tea, new BigDecimal("10.00"), new BigDecimal("80.00"), null, TaxBasis.RETAIL_PRICE, new BigDecimal("100.00"));

            final Totals totals = SaleCalculator.calculate(TaxPricingMode.TAX_EXCLUSIVE, new BigDecimal("100.00"),
                    List.of(item), Map.of(tea.getId(), tea), registeredStore, registeredCustomer);

            assertThat(totals.subtotal()).isEqualByComparingTo("800.00");
            assertThat(totals.discount()).isEqualByComparingTo("100.00");
            assertThat(totals.taxable()).isEqualByComparingTo("700.00");

            final SaleCalculator.Line line = totals.lines().get(0);
            assertThat(line.taxBasis()).isEqualTo(TaxBasis.RETAIL_PRICE);
            assertThat(line.taxBase()).isEqualByComparingTo("1000.00");
            assertThat(line.salesTaxAmount()).isEqualByComparingTo("180.00");
            assertThat(totals.salesTax()).isEqualByComparingTo("180.00");
            assertThat(totals.total()).isEqualByComparingTo("880.00");
        }

        @Test
        @DisplayName("Rejects Third Schedule item when retailPrice is missing or <= 0")
        void thirdScheduleRequiresPositiveRetailPrice() {
            final Product itemNoMrp = createProduct("Soap", new BigDecimal("50.00"), 18.0, TaxBasis.RETAIL_PRICE, null);
            final CalculateSaleItemRequestDTO item = createItem(itemNoMrp, BigDecimal.ONE, new BigDecimal("50.00"), null, TaxBasis.RETAIL_PRICE, BigDecimal.ZERO);

            assertThatThrownBy(() -> SaleCalculator.calculate(TaxPricingMode.TAX_EXCLUSIVE, BigDecimal.ZERO,
                    List.of(item), Map.of(itemNoMrp.getId(), itemNoMrp), registeredStore, registeredCustomer))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("retailPrice must be greater than zero when taxBasis is RETAIL_PRICE");
        }
    }

    @Nested
    @DisplayName("4. Further Tax Engine (Section 3(1A))")
    class FurtherTaxTests {

        @Test
        @DisplayName("Levies 4% Further Tax on discounted value when Store REGISTERED, Customer UNREGISTERED, Non-3rd Schedule, Non-EndConsumer")
        void furtherTaxAppliesAllConditionsMet() {
            // Selling price = 1000.00, discount = 100.00 -> taxable = 900.00
            // Sales tax = 18% of 900.00 = 162.00
            // Further tax = 4% of 900.00 = 36.00
            // Total = 900.00 + 162.00 + 36.00 = 1098.00
            final Product p = createProduct("Steel Bar", new BigDecimal("1000.00"), 18.0, TaxBasis.TRANSACTION_VALUE, null);
            final CalculateSaleItemRequestDTO item = createItem(p, BigDecimal.ONE, new BigDecimal("1000.00"), null, null, null);

            final Totals totals = SaleCalculator.calculate(TaxPricingMode.TAX_EXCLUSIVE, new BigDecimal("100.00"),
                    List.of(item), Map.of(p.getId(), p), registeredStore, unregisteredCustomer);

            assertThat(totals.furtherTaxApplies()).isTrue();
            assertThat(totals.furtherTax()).isEqualByComparingTo("36.00");
            assertThat(totals.salesTax()).isEqualByComparingTo("162.00");
            assertThat(totals.total()).isEqualByComparingTo("1098.00");
        }

        @Test
        @DisplayName("Further Tax is 0% when Customer is REGISTERED")
        void furtherTaxZeroWhenCustomerRegistered() {
            final Product p = createProduct("Steel Bar", new BigDecimal("1000.00"), 18.0, TaxBasis.TRANSACTION_VALUE, null);
            final CalculateSaleItemRequestDTO item = createItem(p, BigDecimal.ONE, new BigDecimal("1000.00"), null, null, null);

            final Totals totals = SaleCalculator.calculate(TaxPricingMode.TAX_EXCLUSIVE, BigDecimal.ZERO,
                    List.of(item), Map.of(p.getId(), p), registeredStore, registeredCustomer);

            assertThat(totals.furtherTaxApplies()).isFalse();
            assertThat(totals.furtherTax()).isEqualByComparingTo("0.00");
        }

        @Test
        @DisplayName("Further Tax is 0% when Store is UNREGISTERED")
        void furtherTaxZeroWhenStoreUnregistered() {
            final Product p = createProduct("Steel Bar", new BigDecimal("1000.00"), 18.0, TaxBasis.TRANSACTION_VALUE, null);
            final CalculateSaleItemRequestDTO item = createItem(p, BigDecimal.ONE, new BigDecimal("1000.00"), null, null, null);

            final Totals totals = SaleCalculator.calculate(TaxPricingMode.TAX_EXCLUSIVE, BigDecimal.ZERO,
                    List.of(item), Map.of(p.getId(), p), unregisteredStore, unregisteredCustomer);

            assertThat(totals.furtherTaxApplies()).isFalse();
            assertThat(totals.furtherTax()).isEqualByComparingTo("0.00");
            assertThat(totals.salesTax()).isEqualByComparingTo("0.00");
        }

        @Test
        @DisplayName("Further Tax is 0% when Product is Third Schedule item")
        void furtherTaxZeroForThirdSchedule() {
            final Product soap = createProduct("Detergent", new BigDecimal("100.00"), 18.0, TaxBasis.RETAIL_PRICE, new BigDecimal("120.00"));
            final CalculateSaleItemRequestDTO item = createItem(soap, BigDecimal.ONE, new BigDecimal("100.00"), null, TaxBasis.RETAIL_PRICE, new BigDecimal("120.00"));

            final Totals totals = SaleCalculator.calculate(TaxPricingMode.TAX_EXCLUSIVE, BigDecimal.ZERO,
                    List.of(item), Map.of(soap.getId(), soap), registeredStore, unregisteredCustomer);

            assertThat(totals.furtherTaxApplies()).isFalse();
            assertThat(totals.furtherTax()).isEqualByComparingTo("0.00");
        }

        @Test
        @DisplayName("Further Tax is 0% when Buyer is END_CONSUMER")
        void furtherTaxZeroForEndConsumer() {
            final Customer endConsumer = new Customer();
            endConsumer.setId(UUID.randomUUID());
            endConsumer.setBuyerType(BuyerType.END_CONSUMER);
            endConsumer.setSalesTaxRegistrationStatus(TaxRegistrationStatus.UNREGISTERED);

            final Product p = createProduct("Household Utensil", new BigDecimal("500.00"), 18.0, TaxBasis.TRANSACTION_VALUE, null);
            final CalculateSaleItemRequestDTO item = createItem(p, BigDecimal.ONE, new BigDecimal("500.00"), null, null, null);

            final Totals totals = SaleCalculator.calculate(TaxPricingMode.TAX_EXCLUSIVE, BigDecimal.ZERO,
                    List.of(item), Map.of(p.getId(), p), registeredStore, endConsumer);

            assertThat(totals.furtherTaxApplies()).isFalse();
            assertThat(totals.furtherTax()).isEqualByComparingTo("0.00");
        }
    }

    @Nested
    @DisplayName("5. Federal Excise Duty (FED) Compounding")
    class FedCompoundingTests {

        @Test
        @DisplayName("Compounds FED into sales tax base: stTaxBase = taxBase + fedAmount")
        void fedCompoundsIntoSalesTaxBase() {
            // Price = 1000.00, FED rate = 10.0%, Sales Tax rate = 18.0%
            // Tax base = 1000.00
            // FED amount = 1000.00 * 10% = 100.00
            // stTaxBase = 1000.00 + 100.00 = 1100.00
            // Sales tax = 1100.00 * 18% = 198.00
            // Total = 1000.00 + 100.00 + 198.00 = 1298.00
            final Product p = createProduct("Aerated Beverage", new BigDecimal("1000.00"), 18.0, TaxBasis.TRANSACTION_VALUE, null);
            p.setFedApplicable(true);
            p.setFedRate(new BigDecimal("10.0000"));
            p.setFedCalculationType(FedCalculationType.PERCENTAGE_OF_VALUE);

            final CalculateSaleItemRequestDTO item = createItem(p, BigDecimal.ONE, new BigDecimal("1000.00"), null, null, null);

            final Totals totals = SaleCalculator.calculate(TaxPricingMode.TAX_EXCLUSIVE, BigDecimal.ZERO,
                    List.of(item), Map.of(p.getId(), p), registeredStore, registeredCustomer);

            assertThat(totals.fed()).isEqualByComparingTo("100.00");
            assertThat(totals.salesTax()).isEqualByComparingTo("198.00");
            assertThat(totals.total()).isEqualByComparingTo("1298.00");
            assertThat(totals.netPayable()).isEqualByComparingTo("1298.00");
        }
    }

    @Nested
    @DisplayName("6. Withholding Taxes (11th Schedule ST & Section 153 IT)")
    class WithholdingTaxTests {

        @Test
        @DisplayName("Deducts 20% ST WHT and Section 153 IT WHT when Customer is Withholding Agent")
        void withholdingAgentDeductions() {
            // Customer is corporate withholding agent, active ATL
            // Store is Company: IT WHT rate for active company = 5.0%
            // Price = 10,000.00, Sales tax 18% = 1,800.00
            // Total = 11,800.00
            // ST WHT (11th Schedule) = 20% of 1,800.00 = 360.00
            // IT WHT (Sec 153) = 5% of 10,000.00 = 500.00
            // netPayableAmount = 11,800.00 - 360.00 - 500.00 = 10,940.00
            final Customer whtCustomer = new Customer();
            whtCustomer.setId(UUID.randomUUID());
            whtCustomer.setSalesTaxRegistrationStatus(TaxRegistrationStatus.REGISTERED);
            whtCustomer.setBuyerType(BuyerType.BUSINESS);
            whtCustomer.setIsWithholdingAgent(true);
            whtCustomer.setAtlStatus(AtlStatus.ACTIVE);

            final Product p = createProduct("Industrial Machinery Part", new BigDecimal("10000.00"), 18.0, TaxBasis.TRANSACTION_VALUE, null);
            final CalculateSaleItemRequestDTO item = createItem(p, BigDecimal.ONE, new BigDecimal("10000.00"), null, null, null);

            final Totals totals = SaleCalculator.calculate(TaxPricingMode.TAX_EXCLUSIVE, BigDecimal.ZERO,
                    List.of(item), Map.of(p.getId(), p), registeredStore, whtCustomer);

            assertThat(totals.total()).isEqualByComparingTo("11800.00");
            assertThat(totals.salesTaxWithheld()).isEqualByComparingTo("360.00");
            assertThat(totals.incomeTaxWithheld()).isEqualByComparingTo("500.00");
            assertThat(totals.netPayable()).isEqualByComparingTo("10940.00");
        }

        @Test
        @DisplayName("IT WHT uses 10% for non-ATL company store")
        void withholdingAgentNonAtlCompanyStore() {
            final Customer whtCustomer = new Customer();
            whtCustomer.setId(UUID.randomUUID());
            whtCustomer.setSalesTaxRegistrationStatus(TaxRegistrationStatus.REGISTERED);
            whtCustomer.setBuyerType(BuyerType.BUSINESS);
            whtCustomer.setIsWithholdingAgent(true);
            whtCustomer.setAtlStatus(AtlStatus.INACTIVE);

            final Product p = createProduct("Industrial Chemical", new BigDecimal("10000.00"), 18.0, TaxBasis.TRANSACTION_VALUE, null);
            final CalculateSaleItemRequestDTO item = createItem(p, BigDecimal.ONE, new BigDecimal("10000.00"), null, null, null);

            final Totals totals = SaleCalculator.calculate(TaxPricingMode.TAX_EXCLUSIVE, BigDecimal.ZERO,
                    List.of(item), Map.of(p.getId(), p), registeredStore, whtCustomer);

            // Company non-ATL = 10%
            assertThat(totals.incomeTaxWithheld()).isEqualByComparingTo("1000.00");
            assertThat(totals.salesTaxWithheld()).isEqualByComparingTo("360.00");
            assertThat(totals.netPayable()).isEqualByComparingTo("10440.00");
        }
    }
}
