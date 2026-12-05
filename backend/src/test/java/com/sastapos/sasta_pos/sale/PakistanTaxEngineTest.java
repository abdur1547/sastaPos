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
import com.sastapos.sasta_pos.util.BadRequestException;
import com.sastapos.sasta_pos.vendor.TaxRegistrationStatus;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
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
        // One treatment per product: 18% is standard, other positive rates are reduced, none is exempt.
        if (basis == TaxBasis.RETAIL_PRICE) {
            p.setTaxClassification(TaxClassification.THIRD_SCHEDULE);
        } else if (taxRate == null || taxRate == 0.0) {
            p.setTaxClassification(TaxClassification.EXEMPT);
        } else if (taxRate == 18.0) {
            p.setTaxClassification(TaxClassification.STANDARD_RATED);
        } else {
            p.setTaxClassification(TaxClassification.REDUCED_RATED);
            p.setSalesTaxRate(BigDecimal.valueOf(taxRate));
        }

        final com.sastapos.sasta_pos.units_of_measure.UnitsOfMeasure uom = new com.sastapos.sasta_pos.units_of_measure.UnitsOfMeasure();
        uom.setId(UUID.randomUUID());
        uom.setName("Pieces");
        uom.setCode("PCS");
        uom.setAllowsFraction(true);
        uom.setIsActive(true);
        p.setUnitsOfMeasure(uom);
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
        @DisplayName("Tax-inclusive pricing: the shelf price is paid and tax is taken out of the line amount")
        void inclusivePriceExtractsTaxFromLineAmount() {
            // 10 x Rs 100 shelf price at 18%: value = 1000 / 1.18 = 847.457... -> 847.46, tax = 152.54
            final Product product = createProduct("Sugar 1kg", new BigDecimal("100.00"), 18.0, TaxBasis.TRANSACTION_VALUE, null);
            final CalculateSaleItemRequestDTO item = createItem(product, new BigDecimal("10.00"), new BigDecimal("100.00"), null, null, null);

            final Totals totals = SaleCalculator.calculate(TaxPricingMode.TAX_INCLUSIVE, BigDecimal.ZERO,
                    List.of(item), Map.of(product.getId(), product), registeredStore, registeredCustomer);

            assertThat(totals.lines()).hasSize(1);
            final SaleCalculator.Line line = totals.lines().get(0);
            assertThat(line.unitPrice()).isEqualByComparingTo("100.00");
            assertThat(line.lineSubtotal()).isEqualByComparingTo("1000.00");
            assertThat(line.taxable()).isEqualByComparingTo("847.46");
            assertThat(line.tax()).isEqualByComparingTo("152.54");
            assertThat(totals.subtotal()).isEqualByComparingTo("1000.00");
            assertThat(totals.taxable()).isEqualByComparingTo("847.46");
            assertThat(totals.salesTax()).isEqualByComparingTo("152.54");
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

            assertThat(totals.lines().get(0).unitPrice()).isEqualByComparingTo("150.00");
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
            // Shares are truncated and the last line takes the remainder (same as the device):
            // Line 1 share: 10 * 100 / 600 = 1.666... -> 1.66
            // Line 2 share: 10 * 200 / 600 = 3.333... -> 3.33
            // Line 3 share: 10 - 1.66 - 3.33 = 5.01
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
            assertThat(d1).isEqualByComparingTo("1.66");
            assertThat(d2).isEqualByComparingTo("3.33");
            assertThat(d3).isEqualByComparingTo("5.01");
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

    @Nested
    @DisplayName("9. One tax treatment per product, tax-inclusive shelf prices")
    class TaxTreatmentInclusiveTests {

        private Totals sell(final Product product, final String qty, final String discount) {
            final CalculateSaleItemRequestDTO item = createItem(product, new BigDecimal(qty), product.getUnitPrice(), null, null, null);
            return SaleCalculator.calculate(TaxPricingMode.TAX_INCLUSIVE, new BigDecimal(discount),
                    List.of(item), Map.of(product.getId(), product), registeredStore, null);
        }

        @Test
        @DisplayName("Standard rate: Rs 1,180 shelf price is value 1,000.00 + tax 180.00")
        void standardRate() {
            final Totals totals = sell(createProduct("Kettle", new BigDecimal("1180.00"), 18.0, null, null), "1", "0");
            assertThat(totals.taxable()).isEqualByComparingTo("1000.00");
            assertThat(totals.salesTax()).isEqualByComparingTo("180.00");
            assertThat(totals.total()).isEqualByComparingTo("1180.00");
        }

        @Test
        @DisplayName("3rd Schedule: tax comes from the printed retail price even when sold for less")
        void thirdScheduleTaxedOnPrintedPrice() {
            // Printed Rs 120, sold for Rs 110: tax = 120 - 120/1.18 = 18.31; value = 110 - 18.31 = 91.69
            final Totals totals = sell(createProduct("Juice", new BigDecimal("110.00"), 18.0, TaxBasis.RETAIL_PRICE,
                    new BigDecimal("120.00")), "1", "0");
            assertThat(totals.salesTax()).isEqualByComparingTo("18.31");
            assertThat(totals.taxable()).isEqualByComparingTo("91.69");
            assertThat(totals.total()).isEqualByComparingTo("110.00");
            assertThat(totals.lines().get(0).taxBase()).isEqualByComparingTo("120.00");
        }

        @Test
        @DisplayName("Reduced rate uses the product's own rate")
        void reducedRate() {
            // Rs 110 at 10%: value = 100.00, tax = 10.00
            final Totals totals = sell(createProduct("Tractor part", new BigDecimal("110.00"), 10.0, null, null), "1", "0");
            assertThat(totals.lines().get(0).salesTaxRate()).isEqualByComparingTo("10.0000");
            assertThat(totals.salesTax()).isEqualByComparingTo("10.00");
            assertThat(totals.taxable()).isEqualByComparingTo("100.00");
        }

        @Test
        @DisplayName("Exempt and zero-rated goods carry no tax")
        void exemptAndZeroRated() {
            final Product exempt = createProduct("Fresh milk", new BigDecimal("200.00"), null, null, null);
            final Product zero = createProduct("Export good", new BigDecimal("300.00"), 18.0, null, null);
            zero.setTaxClassification(TaxClassification.ZERO_RATED);
            assertThat(sell(exempt, "1", "0").salesTax()).isEqualByComparingTo("0.00");
            assertThat(sell(zero, "1", "0").salesTax()).isEqualByComparingTo("0.00");
            assertThat(sell(zero, "1", "0").total()).isEqualByComparingTo("300.00");
        }

        @Test
        @DisplayName("Invoice discount lowers the amount paid before tax is taken out")
        void discountBeforeTax() {
            // 1,180 - 118 = 1,062 paid; value = 1062 / 1.18 = 900.00; tax = 162.00
            final Totals totals = sell(createProduct("Kettle", new BigDecimal("1180.00"), 18.0, null, null), "1", "118.00");
            assertThat(totals.subtotal()).isEqualByComparingTo("1180.00");
            assertThat(totals.discount()).isEqualByComparingTo("118.00");
            assertThat(totals.taxable()).isEqualByComparingTo("900.00");
            assertThat(totals.salesTax()).isEqualByComparingTo("162.00");
            assertThat(totals.total()).isEqualByComparingTo("1062.00");
        }

        @Test
        @DisplayName("Unregistered store charges no sales tax")
        void unregisteredStoreHasNoTax() {
            final Product p = createProduct("Kettle", new BigDecimal("1180.00"), 18.0, null, null);
            final CalculateSaleItemRequestDTO item = createItem(p, BigDecimal.ONE, p.getUnitPrice(), null, null, null);
            final Totals totals = SaleCalculator.calculate(TaxPricingMode.TAX_INCLUSIVE, BigDecimal.ZERO,
                    List.of(item), Map.of(p.getId(), p), unregisteredStore, null);
            assertThat(totals.salesTax()).isEqualByComparingTo("0.00");
            assertThat(totals.total()).isEqualByComparingTo("1180.00");
        }
    }

}
