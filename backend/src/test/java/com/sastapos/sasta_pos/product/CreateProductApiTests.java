package com.sastapos.sasta_pos.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.sastapos.sasta_pos.auth.support.TestDataFactory;
import com.sastapos.sasta_pos.product.support.ProductApiTestBase;
import com.sastapos.sasta_pos.stock_movement.StockMovement;
import com.sastapos.sasta_pos.stock_movement.StockMovementType;
import com.sastapos.sasta_pos.store.RowStatus;
import com.sastapos.sasta_pos.units_of_measure.UnitsOfMeasure;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;


/** Use case 4 — add product. */
class CreateProductApiTests extends ProductApiTestBase {

    // ---------- happy paths ----------

    @Test
    void shouldCreateProductWithOnlyRequiredFieldsAndApplyDefaults() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);
        final String name = productName();
        final String pct = uniquePct();

        final ResponseEntity<String> response = postJson(PRODUCTS_URL, """
                {"name": "%s", "pctCode": "%s", "unitPrice": 10.5, "unitOfMeasureId": "%s"}"""
                .formatted(name, pct, unit.getId()), owner.token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        final Map<String, Object> product = JsonPath.read(response.getBody(), "$");
        assertProductShape(product);
        assertThat(product)
                .containsEntry("name", name)
                .containsEntry("pctCode", pct)
                .containsEntry("sku", null)
                .containsEntry("barCode", null)
                .containsEntry("description", null)
                .containsEntry("status", "ACTIVE")
                .containsEntry("taxBasis", "TRANSACTION_VALUE")
                .containsEntry("retailPrice", null)
                .containsEntry("taxClassification", "STANDARD_RATED")
                .containsEntry("sroScheduleNo", null)
                .containsEntry("fedApplicable", false)
                .containsEntry("fedCalculationType", "PERCENTAGE_OF_VALUE")
                .containsEntry("unitOfMeasureId", unit.getId().toString())
                .containsEntry("storeId", owner.storeId().toString());
        assertThat(product).containsEntry("salesTaxRate", null).containsEntry("sroItemSerialNo", null);
        assertDecimal(response.getBody(), "$.unitPrice", "10.50");
        assertDecimal(response.getBody(), "$.stockQuantity", "0");
        assertDecimal(response.getBody(), "$.fedRate", "0.0000");
        assertThat((String) product.get("createdAt")).isNotBlank();
        assertThat(stockMovementRepository.count()).isZero();
    }

    @Test
    void shouldCreateProductWithAllFieldsAndRecordInitialStockMovement() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);
        final String sku = uniqueSku();

        final ResponseEntity<String> response = postJson(PRODUCTS_URL, """
                {"name": "  Padded Name  ", "sku": "%s", "barCode": "8901234567890",
                 "pctCode": "  2106.9090 ", "description": "Cold drink", "unitPrice": 99.99,
                 "stockQuantity": 12.5, "unitOfMeasureId": "%s",
                 "taxClassification": "REDUCED_RATED", "salesTaxRate": 10, "sroScheduleNo": "EIGHTH SCHEDULE Table 1",
                 "sroItemSerialNo": " 82 "}"""
                .formatted(sku, unit.getId()), owner.token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        final Map<String, Object> product = JsonPath.read(response.getBody(), "$");
        assertThat(product)
                .containsEntry("name", "Padded Name")
                .containsEntry("sku", sku)
                .containsEntry("barCode", "8901234567890")
                .containsEntry("pctCode", "2106.9090")
                .containsEntry("description", "Cold drink");
        assertDecimal(response.getBody(), "$.unitPrice", "99.99");
        assertDecimal(response.getBody(), "$.stockQuantity", "12.5");
        assertThat(product)
                .containsEntry("taxClassification", "REDUCED_RATED")
                .containsEntry("taxBasis", "TRANSACTION_VALUE")
                .containsEntry("sroScheduleNo", "EIGHTH SCHEDULE Table 1")
                .containsEntry("sroItemSerialNo", "82");
        assertDecimal(response.getBody(), "$.salesTaxRate", "10.0000");

        final List<StockMovement> movements = stockMovementRepository.findAll();
        assertThat(movements).hasSize(1);
        final StockMovement movement = movements.get(0);
        assertThat(movement.getType()).isEqualTo(StockMovementType.ADJUSTMENT_IN);
        assertThat(movement.getQuantity()).isEqualByComparingTo("12.5");
        assertThat(movement.getQuantityBefore()).isEqualByComparingTo("0");
        assertThat(movement.getQuantityAfter()).isEqualByComparingTo("12.5");
        assertThat(movement.getDescription()).isNotBlank();
        assertThat(movement.getStore().getId()).isEqualTo(owner.storeId());
        assertThat(productRepository.count()).isEqualTo(1);
    }

    @Test
    void shouldRequireTheFieldsEachTaxTreatmentNeeds() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);

        assertErrorMessage(postJson(PRODUCTS_URL, productJson(productName(), null, null, uniquePct(), "1.00",
                null, unit.getId(), "\"taxClassification\": \"EXEMPT\""), owner.token()),
                HttpStatus.BAD_REQUEST, "sroScheduleNo is required for exempt goods");
        assertErrorMessage(postJson(PRODUCTS_URL, productJson(productName(), null, null, uniquePct(), "1.00",
                null, unit.getId(), "\"taxClassification\": \"ZERO_RATED\", \"sroScheduleNo\": \"5th Schedule\""),
                owner.token()), HttpStatus.BAD_REQUEST, "sroItemSerialNo is required for zero-rated goods");
        for (final String rate : List.of("0", "18", "25")) {
            assertErrorResponse(postJson(PRODUCTS_URL, productJson(productName(), null, null, uniquePct(), "1.00",
                    null, unit.getId(), """
                    "taxClassification": "REDUCED_RATED", "salesTaxRate": %s, "sroScheduleNo": "s",
                    "sroItemSerialNo": "1"
                    """.formatted(rate)), owner.token()), HttpStatus.BAD_REQUEST);
        }
        assertThat(productRepository.count()).isZero();

        final ResponseEntity<String> exempt = postJson(PRODUCTS_URL, productJson(productName(), null, null,
                uniquePct(), "1.00", null, unit.getId(), """
                "taxClassification": "EXEMPT", "sroScheduleNo": "6th Schd Table I", "sroItemSerialNo": "5",
                "salesTaxRate": 5, "retailPrice": 9
                """), owner.token());
        assertThat(exempt.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        // Fields the treatment does not use are not kept.
        assertThat((Object) JsonPath.read(exempt.getBody(), "$.salesTaxRate")).isNull();
        assertThat(productRepository.count()).isEqualTo(1);
    }

    @Test
    void shouldNotRecordStockMovementWhenStockQuantityIsZero() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);

        createProduct(owner.token(), productJson(productName(), null, null, uniquePct(), "1.00", "0",
                unit.getId(), null));

        assertThat(stockMovementRepository.count()).isZero();
    }

    @Test
    void shouldAllowWholeStockForUnitThatDoesNotAllowFractions() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure piece = seedUnit(false);

        final UUID id = createProductWithStock(owner.token(), piece.getId(), "5.00");

        assertThat(productRepository.findById(id)).isPresent();
    }

    @Test
    void shouldAllowTheSameNameTwiceAndSameSkuInDifferentStores() {
        final StoreOwner first = createStore();
        final StoreOwner second = createStore();
        final UnitsOfMeasure unit = seedUnit(true);
        final String sku = uniqueSku();
        final String pct = uniquePct();
        final String barCode = "BC-" + UUID.randomUUID();

        createProduct(first.token(), productJson("Same Name", sku, barCode, pct, "1", null, unit.getId(), null));
        createProduct(first.token(), productJson("Same Name", null, null, uniquePct(), "1", null, unit.getId(), null));
        createProduct(second.token(), productJson("Same Name", sku, barCode, pct, "1", null, unit.getId(), null));

        assertThat(productRepository.count()).isEqualTo(3);
    }

    @Test
    void shouldAllowCashierWithStoreToCreateProduct() {
        final StoreOwner owner = createStore();
        final String cashierToken = signupCashierAttachedToStore(owner.storeId());
        final UnitsOfMeasure unit = seedUnit(true);

        final ResponseEntity<String> response = postJson(PRODUCTS_URL, productJson(unit.getId()), cashierToken);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat((String) JsonPath.read(response.getBody(), "$.storeId")).isEqualTo(owner.storeId().toString());
    }

    // ---------- auth / store ----------

    @Test
    void shouldRejectUnauthenticatedRequest() {
        final ResponseEntity<String> response = postJson(PRODUCTS_URL, productJson(seedUnit(true).getId()));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldReturnNotFoundWhenUserHasNoStore() {
        final String token = signupAndGetToken(TestDataFactory.personName(), TestDataFactory.uniqueEmail(),
                TestDataFactory.validPassword());

        final ResponseEntity<String> response = postJson(PRODUCTS_URL, productJson(seedUnit(true).getId()), token);

        assertErrorMessage(response, HttpStatus.NOT_FOUND, "You don't have a store yet");
    }

    // ---------- body validation ----------

    @Test
    void shouldRejectMissingRequiredFields() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);

        assertBadRequest(owner, """
                {"pctCode": "p1", "unitPrice": 1, "unitOfMeasureId": "%s"}""".formatted(unit.getId()));
        assertBadRequest(owner, """
                {"name": "n", "unitPrice": 1, "unitOfMeasureId": "%s"}""".formatted(unit.getId()));
        assertBadRequest(owner, """
                {"name": "n", "pctCode": "p1", "unitOfMeasureId": "%s"}""".formatted(unit.getId()));
        assertBadRequest(owner, """
                {"name": "n", "pctCode": "p1", "unitPrice": 1}""");
        assertBadRequest(owner, "{}");
        assertThat(productRepository.count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"\"", "\"   \"", "null"})
    void shouldRejectBlankOrNullNameAndPctCode(final String value) {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);

        assertBadRequest(owner, """
                {"name": %s, "pctCode": "%s", "unitPrice": 1, "unitOfMeasureId": "%s"}"""
                .formatted(value, uniquePct(), unit.getId()));
        assertBadRequest(owner, """
                {"name": "n", "pctCode": %s, "unitPrice": 1, "unitOfMeasureId": "%s"}"""
                .formatted(value, unit.getId()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"\"", "\"  \""})
    void shouldRejectBlankSkuAndBarCodeWhenProvided(final String value) {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);

        assertBadRequest(owner, """
                {"name": "n", "sku": %s, "pctCode": "%s", "unitPrice": 1, "unitOfMeasureId": "%s"}"""
                .formatted(value, uniquePct(), unit.getId()));
        assertBadRequest(owner, """
                {"name": "n", "barCode": %s, "pctCode": "%s", "unitPrice": 1, "unitOfMeasureId": "%s"}"""
                .formatted(value, uniquePct(), unit.getId()));
    }

    @Test
    void shouldRejectTooLongTextFields() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);
        final String tooLong = "x".repeat(256);

        assertBadRequest(owner, productJson(tooLong, null, null, uniquePct(), "1", null, unit.getId(), null));
        assertBadRequest(owner, productJson("n", tooLong, null, uniquePct(), "1", null, unit.getId(), null));
        assertBadRequest(owner, productJson("n", null, tooLong, uniquePct(), "1", null, unit.getId(), null));
        assertBadRequest(owner, productJson("n", null, null, tooLong, "1", null, unit.getId(), null));
        assertBadRequest(owner, """
                {"name": "n", "pctCode": "%s", "unitPrice": 1, "unitOfMeasureId": "%s",
                 "description": "%s"}""".formatted(uniquePct(), unit.getId(), "d".repeat(5001)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-0.01", "-5", "1.234", "12345678901234567.00", "\"abc\"", "null", "[]"})
    void shouldRejectInvalidUnitPrice(final String price) {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);

        assertBadRequest(owner, productJson("n", null, null, uniquePct(), price, null, unit.getId(), null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "-0.01", "1.005", "\"abc\"", "{}"})
    void shouldRejectInvalidStockQuantity(final String stock) {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);

        assertBadRequest(owner, productJson("n", null, null, uniquePct(), "1", stock, unit.getId(), null));
    }

    @Test
    void shouldAcceptZeroPrice() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);

        createProduct(owner.token(), productJson("free", null, null, uniquePct(), "0", null, unit.getId(), null));
    }

    @Test
    void shouldRejectMalformedIdentifiers() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);

        assertBadRequest(owner, """
                {"name": "n", "pctCode": "p", "unitPrice": 1, "unitOfMeasureId": "not-a-uuid"}""");
        assertBadRequest(owner, productJson("n", null, null, uniquePct(), "1", null, unit.getId(),
                "\"taxClassification\": \"NOPE\""));
        assertBadRequest(owner, productJson("n", null, null, uniquePct(), "1", null, unit.getId(),
                "\"salesTaxRate\": \"abc\""));
        assertBadRequest(owner, productJson("n", null, null, uniquePct(), "1", null, unit.getId(),
                "\"taxCategoryIds\": []"));
    }

    @Test
    void shouldRejectUnknownProperties() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);

        assertBadRequest(owner, """
                {"name": "n", "pctCode": "p", "unitPrice": 1, "unitOfMeasureId": "%s",
                 "status": "INACTIVE"}""".formatted(unit.getId()));
        assertBadRequest(owner, """
                {"name": "n", "pctCode": "p", "unitPrice": 1, "unitOfMeasureId": "%s",
                 "storeId": "%s"}""".formatted(unit.getId(), UUID.randomUUID()));
    }

    @Test
    void shouldRejectMalformedJsonAndEmptyBody() {
        final StoreOwner owner = createStore();

        assertBadRequest(owner, "{not json");
        assertBadRequest(owner, "");
        assertBadRequest(owner, "[]");
    }

    // ---------- business rules ----------

    @Test
    void shouldReturnNotFoundForUnknownUnitOfMeasure() {
        final StoreOwner owner = createStore();

        final ResponseEntity<String> response = postJson(PRODUCTS_URL, productJson(UUID.randomUUID()), owner.token());

        assertErrorMessage(response, HttpStatus.NOT_FOUND, "Unit of measure not found");
    }

    @Test
    void shouldRejectInactiveUnitOfMeasure() {
        final StoreOwner owner = createStore();

        final ResponseEntity<String> response = postJson(PRODUCTS_URL,
                productJson(seedInactiveUnit().getId()), owner.token());

        assertErrorMessage(response, HttpStatus.BAD_REQUEST, "Unit of measure is not active");
    }

    @Test
    void shouldRejectFractionalStockForUnitThatDoesNotAllowFractions() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure piece = seedUnit(false);

        final ResponseEntity<String> response = postJson(PRODUCTS_URL,
                productJson("n", null, null, "p", "1", "2.5", piece.getId(), null), owner.token());

        assertErrorResponse(response, HttpStatus.BAD_REQUEST);
        assertThat(productRepository.count()).isZero();
    }

    @Test
    void shouldRejectDuplicateSkuBarCodeAndPctCodeWithinStoreIgnoringCase() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);
        final String pct1 = "0902.1000";
        final String pct2 = "0902.2000";
        final String pct3 = "0902.3000";
        createProduct(owner.token(), productJson("a", "Sku-1", "Bar-1", pct1, "1", null, unit.getId(), null));

        assertErrorMessage(postJson(PRODUCTS_URL,
                productJson("b", "SKU-1", null, pct2, "1", null, unit.getId(), null), owner.token()),
                HttpStatus.CONFLICT, "A product with this sku already exists");
        assertErrorMessage(postJson(PRODUCTS_URL,
                productJson("b", null, "BAR-1", pct3, "1", null, unit.getId(), null), owner.token()),
                HttpStatus.CONFLICT, "A product with this barCode already exists");
        assertErrorMessage(postJson(PRODUCTS_URL,
                productJson("b", null, null, pct1, "1", null, unit.getId(), null), owner.token()),
                HttpStatus.CONFLICT, "A product with this pctCode already exists");
        assertThat(productRepository.count()).isEqualTo(1);
    }

    @Test
    void shouldRejectRetailPriceTaxBasisWithoutRetailPrice() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);

        assertErrorMessage(postJson(PRODUCTS_URL, """
                {"name": "Juice", "pctCode": "%s", "unitPrice": 100.0, "unitOfMeasureId": "%s",
                 "taxBasis": "RETAIL_PRICE"}""".formatted(uniquePct(), unit.getId()), owner.token()),
                HttpStatus.BAD_REQUEST, "retailPrice (printed retail price) must be greater than zero for 3rd Schedule goods");

        assertErrorMessage(postJson(PRODUCTS_URL, """
                {"name": "Juice", "pctCode": "%s", "unitPrice": 100.0, "unitOfMeasureId": "%s",
                 "taxBasis": "RETAIL_PRICE", "retailPrice": 0.00}""".formatted(uniquePct(), unit.getId()), owner.token()),
                HttpStatus.BAD_REQUEST, "retailPrice (printed retail price) must be greater than zero for 3rd Schedule goods");
    }

    @Test
    void shouldCreateProductWithRetailPriceTaxBasisAndFed() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);

        final ResponseEntity<String> response = postJson(PRODUCTS_URL, """
                {"name": "Beverage", "pctCode": "%s", "unitPrice": 100.0, "unitOfMeasureId": "%s",
                 "taxBasis": "RETAIL_PRICE", "retailPrice": 120.00, "fedApplicable": true,
                 "fedRate": 5.0, "fedCalculationType": "PERCENTAGE_OF_RETAIL_PRICE"}"""
                .formatted(uniquePct(), unit.getId()), owner.token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        final Map<String, Object> product = JsonPath.read(response.getBody(), "$");
        assertThat(product).containsEntry("taxBasis", "RETAIL_PRICE");
        assertThat(product).containsEntry("taxClassification", "THIRD_SCHEDULE");
        assertThat(product).containsEntry("fedApplicable", true);
        assertThat(product).containsEntry("fedCalculationType", "PERCENTAGE_OF_RETAIL_PRICE");
        assertDecimal(response.getBody(), "$.retailPrice", "120.00");
        assertDecimal(response.getBody(), "$.fedRate", "5.0000");
    }

    @Test
    void shouldRejectInvalidPctCode() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);

        assertErrorMessage(postJson(PRODUCTS_URL, """
                {"name": "Tea", "pctCode": "12345", "unitPrice": 50.0, "unitOfMeasureId": "%s"}"""
                .formatted(unit.getId()), owner.token()),
                HttpStatus.BAD_REQUEST, "pctCode must be an 8-digit Pakistan Customs Tariff code (e.g. 0902.4010 or 09024010)");
    }

    @Test
    void shouldEnforceHsUomValidation() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure kwh = new UnitsOfMeasure();
        kwh.setName("kwh-" + UUID.randomUUID());
        kwh.setCode("KWH-" + UUID.randomUUID());
        kwh.setAllowsFraction(true);
        kwh.setIsActive(true);
        kwh.setFbrUomDescription("Kilowatt Hour");
        kwh.setFbrUomCode("U1000045");
        unitsOfMeasureRepository.save(kwh);

        // PCT 0902.3000 is for tea (Chapter 09 -> KG, G, PCS). KWH is not permitted.
        assertErrorMessage(postJson(PRODUCTS_URL, """
                {"name": "Tea", "pctCode": "0902.3000", "unitPrice": 50.0, "unitOfMeasureId": "%s"}"""
                .formatted(kwh.getId()), owner.token()),
                HttpStatus.BAD_REQUEST, "Unit of measure '" + kwh.getName() + "' (Kilowatt Hour) is not permitted for PCT code '0902.3000' under the FBR schedule");
    }

    @Test
    void shouldNotPersistProductOrMovementWhenValidationFailsAfterPartialWork() {
        final StoreOwner owner = createStore();
        final UnitsOfMeasure unit = seedUnit(true);

        postJson(PRODUCTS_URL, productJson("n", null, null, uniquePct(), "1", "10", unit.getId(),
                "\"taxClassification\": \"EXEMPT\""), owner.token());

        assertThat(productRepository.count()).isZero();
        assertThat(stockMovementRepository.count()).isZero();
        assertThat(productRepository.findAll()).noneMatch(p -> p.getStatus() == RowStatus.INACTIVE);
    }

    private void assertBadRequest(final StoreOwner owner, final String body) {
        assertErrorResponse(postJson(PRODUCTS_URL, body, owner.token()), HttpStatus.BAD_REQUEST);
    }

}
