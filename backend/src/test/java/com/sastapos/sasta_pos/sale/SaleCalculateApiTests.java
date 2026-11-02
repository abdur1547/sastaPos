package com.sastapos.sasta_pos.sale;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.sastapos.sasta_pos.customer.BuyerType;
import com.sastapos.sasta_pos.customer.Customer;
import com.sastapos.sasta_pos.product.Product;
import com.sastapos.sasta_pos.product.TaxBasis;
import com.sastapos.sasta_pos.product.TaxClassification;
import com.sastapos.sasta_pos.sale.support.SaleApiTestBase;
import com.sastapos.sasta_pos.sale_item.SaleItem;
import com.sastapos.sasta_pos.sale_item.SaleItemRepository;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.store.TaxpayerCategory;
import com.sastapos.sasta_pos.vendor.TaxRegistrationStatus;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class SaleCalculateApiTests extends SaleApiTestBase {

    private static final String CALCULATE_URL = "/api/sales/calculate";

    @Autowired
    private SaleItemRepository saleItemRepository;

    private StoreOwner owner;
    private UUID standardProduct;
    private UUID thirdScheduleProduct;
    private UUID unitId;

    @BeforeEach
    void setUpStore() {
        owner = createStore();
        final Store store = storeRepository.findById(owner.storeId()).orElseThrow();
        store.setSalesTaxRegistrationStatus(TaxRegistrationStatus.REGISTERED);
        store.setStrn("1234567890123");
        store.setTaxpayerCategory(TaxpayerCategory.COMPANY);
        storeRepository.save(store);

        unitId = seedUnit(false).getId();
        final UUID tax18Id = seedTaxCategory(18.0).getId();

        // 1. Standard Rated Product (Transaction Value)
        standardProduct = createProduct(owner.token(), productJson(
                "Standard Basmati Rice 25kg", null, null, "1006.3010",
                "1000.00", "50", unitId, "[\"" + tax18Id + "\"]"));

        // 2. Third Schedule Product (Printed Retail Price MRP)
        final String soapJson = """
                {
                  "name": "Third Schedule Soap",
                  "pctCode": "3401.1100",
                  "unitPrice": 80.00,
                  "stockQuantity": 100.00,
                  "unitOfMeasureId": "%s",
                  "taxBasis": "RETAIL_PRICE",
                  "retailPrice": 100.00,
                  "taxCategoryIds": ["%s"]
                }
                """.formatted(unitId, tax18Id);
        thirdScheduleProduct = createProduct(owner.token(), soapJson);
    }

    private ResponseEntity<String> postCalculate(final String body) {
        return postJson(CALCULATE_URL, body, owner.token());
    }

    @Test
    @DisplayName("POST /api/sales/calculate returns live breakdown preview without mutating database or stock")
    void calculateSaleWithoutSideEffects() {
        final long salesCountBefore = saleRepository.count();
        final long movementsCountBefore = stockMovementRepository.count();
        final BigDecimal stockBefore = stockOf(standardProduct);

        final String request = """
                {
                  "saleType": "DEBIT",
                  "taxPricingMode": "TAX_EXCLUSIVE",
                  "discount": 500.00,
                  "saleItems": [
                    {
                      "productId": "%s",
                      "quantity": 10.00,
                      "unitPrice": 1000.00
                    }
                  ]
                }
                """.formatted(standardProduct);

        final ResponseEntity<String> response = postCalculate(request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        final String body = response.getBody();

        // 10 units @ 1000.00 = 10,000.00 subtotal
        // Invoice discount = 500.00 -> taxable = 9,500.00
        // Customer is null -> walk-in unregistered buyer -> 4% Further Tax applies!
        // Sales Tax (18% of 9,500.00) = 1,710.00
        // Further Tax (4% of 9,500.00) = 380.00
        // Total Amount = 9,500.00 + 1,710.00 + 380.00 = 11,590.00
        assertThat(decimal(body, "$.subtotal")).isEqualByComparingTo("10000.00");
        assertThat(decimal(body, "$.discountAmount")).isEqualByComparingTo("500.00");
        assertThat(decimal(body, "$.taxableAmount")).isEqualByComparingTo("9500.00");
        assertThat(decimal(body, "$.taxAmount")).isEqualByComparingTo("1710.00");
        assertThat(decimal(body, "$.furtherTaxAmount")).isEqualByComparingTo("380.00");
        assertThat(decimal(body, "$.totalAmount")).isEqualByComparingTo("11590.00");
        assertThat(decimal(body, "$.netPayableAmount")).isEqualByComparingTo("11590.00");
        assertThat((Boolean) JsonPath.read(body, "$.furtherTaxApplies")).isTrue();
        assertThat((String) JsonPath.read(body, "$.customerRegistrationStatus")).isEqualTo("UNREGISTERED");

        // Verify line item details
        assertThat(JsonPath.<Integer>read(body, "$.lines.length()")).isEqualTo(1);
        assertThat(decimal(body, "$.lines[0].taxBase")).isEqualByComparingTo("9500.00");
        assertThat(decimal(body, "$.lines[0].salesTaxAmount")).isEqualByComparingTo("1710.00");
        assertThat(decimal(body, "$.lines[0].furtherTaxAmount")).isEqualByComparingTo("380.00");
        assertThat(decimal(body, "$.lines[0].lineTotal")).isEqualByComparingTo("11590.00");

        // Assert strictly NO database or stock mutations
        assertThat(saleRepository.count()).isEqualTo(salesCountBefore);
        assertThat(stockMovementRepository.count()).isEqualTo(movementsCountBefore);
        assertThat(stockOf(standardProduct)).isEqualByComparingTo(stockBefore);
    }

    @Test
    @DisplayName("POST /api/sales/calculate handles TAX_INCLUSIVE price normalization")
    void calculateSaleWithInclusivePricing() {
        // Quoted price 118.00 inclusive of 18% sales tax -> exclusive unit price = 100.0000
        final String request = """
                {
                  "taxPricingMode": "TAX_INCLUSIVE",
                  "discount": 0.00,
                  "saleItems": [
                    {
                      "productId": "%s",
                      "quantity": 5.00,
                      "unitPrice": 118.00
                    }
                  ]
                }
                """.formatted(standardProduct);

        final ResponseEntity<String> response = postCalculate(request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        final String body = response.getBody();

        // Derived exclusive unit price = 100.0000
        // 5 units = 500.00 subtotal, 0 discount -> 500.00 taxable
        // Anonymous customer -> Further Tax 4% = 20.00
        // Sales Tax 18% = 90.00
        // Total = 500.00 + 90.00 + 20.00 = 610.00
        assertThat(decimal(body, "$.subtotal")).isEqualByComparingTo("500.00");
        assertThat(decimal(body, "$.taxAmount")).isEqualByComparingTo("90.00");
        assertThat(decimal(body, "$.furtherTaxAmount")).isEqualByComparingTo("20.00");
        assertThat(decimal(body, "$.totalAmount")).isEqualByComparingTo("610.00");
        assertThat(decimal(body, "$.lines[0].unitPrice")).isEqualByComparingTo("100.0000");
    }

    @Test
    @DisplayName("POST /api/sales/calculate locks Third Schedule tax base to MRP and waives Further Tax for it")
    void calculateSaleWithThirdScheduleAndFurtherTax() {
        // Wholesale selling price = 80.00, MRP = 100.00, Qty = 10
        // Subtotal = 800.00
        // Tax Base = 100.00 * 10 = 1000.00
        // Sales Tax = 18% of 1000.00 = 180.00
        // Further Tax = 0.00 (exempt from Further Tax by Section 3(1A))
        // Total = 800.00 + 180.00 = 980.00
        final String request = """
                {
                  "taxPricingMode": "TAX_EXCLUSIVE",
                  "saleItems": [
                    {
                      "productId": "%s",
                      "quantity": 10.00,
                      "unitPrice": 80.00,
                      "taxBasis": "RETAIL_PRICE",
                      "retailPrice": 100.00
                    }
                  ]
                }
                """.formatted(thirdScheduleProduct);

        final ResponseEntity<String> response = postCalculate(request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        final String body = response.getBody();

        assertThat(decimal(body, "$.subtotal")).isEqualByComparingTo("800.00");
        assertThat(decimal(body, "$.taxableAmount")).isEqualByComparingTo("800.00");
        assertThat(decimal(body, "$.taxAmount")).isEqualByComparingTo("180.00");
        assertThat(decimal(body, "$.furtherTaxAmount")).isEqualByComparingTo("0.00");
        assertThat(decimal(body, "$.totalAmount")).isEqualByComparingTo("980.00");
        assertThat(decimal(body, "$.lines[0].taxBase")).isEqualByComparingTo("1000.00");
    }

    @Test
    @DisplayName("Create sale persists statutory snapshots in sales and sale_items tables")
    void createSalePersistsStatutorySnapshotsInDatabase() {
        // Create registered withholding customer
        final UUID custId = newCustomer(owner.token());
        final Customer customer = customerRepository.findById(custId).orElseThrow();
        customer.setSalesTaxRegistrationStatus(TaxRegistrationStatus.REGISTERED);
        customer.setStrn("9876543210987");
        customer.setNtn("1234567-8");
        customer.setBuyerType(BuyerType.BUSINESS);
        customer.setIsWithholdingAgent(true);
        customer.setAtlStatus(com.sastapos.sasta_pos.customer.AtlStatus.ACTIVE);
        customerRepository.save(customer);

        // Preview sale first
        final String calcRequest = """
                {
                  "saleType": "DEBIT",
                  "customerId": "%s",
                  "taxPricingMode": "TAX_EXCLUSIVE",
                  "discount": 0.00,
                  "saleItems": [
                    {
                      "productId": "%s",
                      "quantity": 2.00,
                      "unitPrice": 1000.00
                    }
                  ]
                }
                """.formatted(custId, standardProduct);

        final ResponseEntity<String> preview = postCalculate(calcRequest);
        assertThat(preview.getStatusCode()).isEqualTo(HttpStatus.OK);

        final String totalAmount = JsonPath.read(preview.getBody(), "$.totalAmount").toString();
        final String netPayable = JsonPath.read(preview.getBody(), "$.netPayableAmount").toString();
        // 2 x 1000 = 2000 subtotal, sales tax 18% = 360.00. Total = 2360.00
        // Customer is withholding agent:
        // ST WHT 20% of 360 = 72.00
        // IT WHT 5% of 2000 = 100.00
        // netPayable = 2360 - 72 - 100 = 2188.00
        assertThat(decimal(preview.getBody(), "$.totalAmount")).isEqualByComparingTo("2360.00");
        assertThat(decimal(preview.getBody(), "$.salesTaxWithheldAmount")).isEqualByComparingTo("72.00");
        assertThat(decimal(preview.getBody(), "$.incomeTaxWithheldAmount")).isEqualByComparingTo("100.00");
        assertThat(decimal(preview.getBody(), "$.netPayableAmount")).isEqualByComparingTo("2188.00");

        // Now post the sale with netPayable
        final String createSaleRequest = """
                {
                  "saleType": "DEBIT",
                  "customerId": "%s",
                  "taxPricingMode": "TAX_EXCLUSIVE",
                  "discount": 0.00,
                  "totalItems": 1,
                  "totalPrice": 2360.00,
                  "netPayable": 2188.00,
                  "totalPaidPrice": 2188.00,
                  "saleItems": [
                    {
                      "productId": "%s",
                      "quantity": 2.00,
                      "unitPrice": 1000.00,
                      "itemTotal": 2000.00
                    }
                  ],
                  "payments": [
                    {
                      "amount": 2188.00,
                      "method": "CASH"
                    }
                  ]
                }
                """.formatted(custId, standardProduct);

        final ResponseEntity<String> createResponse = postJson(SALES_URL, createSaleRequest, owner.token());
        assertThat(createResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        final UUID saleId = UUID.fromString(JsonPath.read(createResponse.getBody(), "$.id"));
        final Sale savedSale = saleRepository.findById(saleId).orElseThrow();

        // Verify Sale snapshots
        assertThat(savedSale.getStoreRegistrationStatusSnapshot()).isEqualTo(TaxRegistrationStatus.REGISTERED);
        assertThat(savedSale.getStoreStrnSnapshot()).isEqualTo("1234567890123");
        assertThat(savedSale.getCustomerRegistrationStatusSnapshot()).isEqualTo(TaxRegistrationStatus.REGISTERED);
        assertThat(savedSale.getCustomerStrnSnapshot()).isEqualTo("9876543210987");
        assertThat(savedSale.getCustomerNtnCnicSnapshot()).isEqualTo("1234567-8");
        assertThat(savedSale.getTaxAmount()).isEqualByComparingTo("360.00");
        assertThat(savedSale.getSalesTaxWithheldAmount()).isEqualByComparingTo("72.00");
        assertThat(savedSale.getIncomeTaxWithheldAmount()).isEqualByComparingTo("100.00");
        assertThat(savedSale.getTotalAmount()).isEqualByComparingTo("2360.00");
        assertThat(savedSale.getNetPayableAmount()).isEqualByComparingTo("2188.00");
        assertThat(savedSale.getRemaining()).isEqualByComparingTo("0.00");

        // Verify SaleItem snapshots
        final SaleItem savedItem = saleItemRepository.findFirstBySaleId(saleId);
        assertThat(savedItem).isNotNull();
        assertThat(savedItem.getPctCode()).isEqualTo("1006.3010");
        assertThat(savedItem.getTaxMode()).isEqualTo("EXCLUSIVE");
        assertThat(savedItem.getTaxBasis()).isEqualTo(TaxBasis.TRANSACTION_VALUE);
        assertThat(savedItem.getTaxBase()).isEqualByComparingTo("2000.00");
        assertThat(savedItem.getSalesTaxRate()).isEqualByComparingTo("18.0000");
        assertThat(savedItem.getSalesTaxAmount()).isEqualByComparingTo("360.00");
        assertThat(savedItem.getSalesTaxWithheldRate()).isEqualByComparingTo("20.0000");
        assertThat(savedItem.getSalesTaxWithheldAmount()).isEqualByComparingTo("72.00");
        assertThat(savedItem.getIncomeTaxWithheldRate()).isEqualByComparingTo("5.0000");
        assertThat(savedItem.getIncomeTaxWithheldAmount()).isEqualByComparingTo("100.00");
        assertThat(savedItem.getTotalTaxAmount()).isEqualByComparingTo("360.00");
        assertThat(savedItem.getLineTotal()).isEqualByComparingTo("2360.00");
        assertThat(savedItem.getTaxClassification()).isEqualTo(TaxClassification.STANDARD_RATED);
        assertThat(savedItem.getTaxDetails()).contains("\"taxBasis\":\"TRANSACTION_VALUE\"");
    }

    @Test
    @DisplayName("Calculate rejects duplicate product IDs")
    void calculateRejectsDuplicateProducts() {
        final String request = """
                {
                  "saleItems": [
                    { "productId": "%s", "quantity": 1.00 },
                    { "productId": "%s", "quantity": 2.00 }
                  ]
                }
                """.formatted(standardProduct, standardProduct);

        assertThat(postCalculate(request).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("Calculate rejects products from other stores with 404")
    void calculateRejectsForeignProduct() {
        final StoreOwner other = createStore();
        final UUID foreign = createProductWithStock(other.token(), unitId, "10");

        final String request = """
                {
                  "saleItems": [
                    { "productId": "%s", "quantity": 1.00 }
                  ]
                }
                """.formatted(foreign);

        assertThat(postCalculate(request).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
