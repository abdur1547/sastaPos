package com.sastapos.sasta_pos.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.sastapos.sasta_pos.product.support.ProductApiTestBase;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** Use case 11 — Inventory stock movement journal and reports. */
class StockMovementJournalApiTests extends ProductApiTestBase {

    @Test
    void shouldListStockMovementsWithFiltersAndSummary() {
        final StoreOwner owner = createStore();
        final UUID unitId = seedUnit(true).getId();
        final UUID prod1 = createProductWithStock(owner.token(), unitId, "20");
        final UUID prod2 = createProductWithStock(owner.token(), unitId, "10");

        // Record some adjustments
        postJson(stockUrl(prod1), stockMovementJson("ADJUSTMENT_IN", "5.00", "Received extra batch"), owner.token());
        postJson(stockUrl(prod1), stockMovementJson("ADJUSTMENT_OUT", "3.00", "Damaged goods"), owner.token());
        postJson(stockUrl(prod2), stockMovementJson("ADJUSTMENT_IN", "15.00", "New stock arrived"), owner.token());

        // 1. List movements
        final ResponseEntity<String> listResponse = getJson("/api/stock-movements?page=0&size=20", owner.token());
        assertThat(listResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        final List<Map<String, Object>> content = JsonPath.read(listResponse.getBody(), "$.content");
        assertThat(content).hasSizeGreaterThanOrEqualTo(5); // 2 initial + 3 manual
        final int totalElements = JsonPath.read(listResponse.getBody(), "$.totalElements");
        assertThat(totalElements).isGreaterThanOrEqualTo(5);

        // Check columns in item
        final Map<String, Object> firstItem = content.get(0);
        assertThat(firstItem).containsKeys("id", "occurredAt", "type", "direction", "movementLabel",
                "quantity", "quantityBefore", "quantityAfter", "costStatus", "description", "product", "syncStatus");

        // 2. Filter by product
        final ResponseEntity<String> prod1Response = getJson("/api/stock-movements?productId=" + prod1, owner.token());
        assertThat(prod1Response.getStatusCode()).isEqualTo(HttpStatus.OK);
        final List<Map<String, Object>> prod1Content = JsonPath.read(prod1Response.getBody(), "$.content");
        assertThat(prod1Content).allSatisfy(item -> {
            final String pId = JsonPath.read(item, "$.product.id");
            assertThat(pId).isEqualTo(prod1.toString());
        });

        // 3. Filter by direction IN
        final ResponseEntity<String> inResponse = getJson("/api/stock-movements?direction=IN", owner.token());
        assertThat(inResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        final List<Map<String, Object>> inContent = JsonPath.read(inResponse.getBody(), "$.content");
        assertThat(inContent).allSatisfy(item -> assertThat(item.get("direction")).isEqualTo("IN"));

        // 4. Filter by search
        final ResponseEntity<String> searchResponse = getJson("/api/stock-movements?search=Damaged", owner.token());
        assertThat(searchResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        final List<Map<String, Object>> searchContent = JsonPath.read(searchResponse.getBody(), "$.content");
        assertThat(searchContent).hasSize(1);
        assertThat((String) searchContent.get(0).get("description")).contains("Damaged goods");

        // 5. Summary
        final ResponseEntity<String> summaryResponse = getJson("/api/stock-movements/summary", owner.token());
        assertThat(summaryResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        final Number movementCount = JsonPath.read(summaryResponse.getBody(), "$.movementCount");
        assertThat(movementCount.intValue()).isGreaterThanOrEqualTo(5);
        final List<Map<String, Object>> units = JsonPath.read(summaryResponse.getBody(), "$.quantitiesByUnit");
        assertThat(units).isNotEmpty();

        // 6. Product history endpoint GET /api/products/{id}/stock-movements
        final ResponseEntity<String> productHistory = getJson("/api/products/" + prod1 + "/stock-movements", owner.token());
        assertThat(productHistory.getStatusCode()).isEqualTo(HttpStatus.OK);
        final List<Map<String, Object>> histContent = JsonPath.read(productHistory.getBody(), "$.content");
        assertThat(histContent).hasSize(3);

        // 7. Reject conflicting productId in product history route
        final ResponseEntity<String> conflict = getJson("/api/products/" + prod1 + "/stock-movements?productId=" + prod2, owner.token());
        assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // 8. CSV Report
        final HttpHeaders authHeaders = new HttpHeaders();
        authHeaders.setBearerAuth(owner.token());
        final ResponseEntity<byte[]> csvReport = restTemplate.exchange(
                "/api/reports/inventory-report?from_date=2026-01-01&to_date=2026-12-31&format=CSV",
                org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(authHeaders),
                byte[].class
        );
        assertThat(csvReport.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(csvReport.getHeaders().getContentType().toString()).contains("text/csv");
        final String csvText = new String(csvReport.getBody());
        assertThat(csvText).contains("Inventory Movement Report");
        assertThat(csvText).contains("Damaged goods");

        // 9. PDF Report
        final ResponseEntity<byte[]> pdfReport = restTemplate.exchange(
                "/api/reports/inventory-report?from_date=2026-01-01&to_date=2026-12-31&format=PDF",
                org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(authHeaders),
                byte[].class
        );
        assertThat(pdfReport.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(pdfReport.getHeaders().getContentType().toString()).contains("application/pdf");
        final String pdfText = new String(pdfReport.getBody());
        assertThat(pdfText).startsWith("%PDF-1.4");

        // 10. Validation errors on report
        final ResponseEntity<String> invalidDates = getJson(
                "/api/reports/inventory-report?from_date=2026-12-31&to_date=2026-01-01&format=CSV", owner.token());
        assertThat(invalidDates.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        final ResponseEntity<String> invalidFormat = getJson(
                "/api/reports/inventory-report?from_date=2026-01-01&to_date=2026-12-31&format=XYZ", owner.token());
        assertThat(invalidFormat.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void shouldFilterInventoryReportCsvAndPdfByFilters() {
        final StoreOwner owner = createStore();
        final UUID unitId = seedUnit(true).getId();
        final UUID prod1 = createProductWithStock(owner.token(), unitId, "20");

        postJson(stockUrl(prod1), stockMovementJson("ADJUSTMENT_IN", "5.00", "Surplus stock receipt"), owner.token());
        postJson(stockUrl(prod1), stockMovementJson("ADJUSTMENT_OUT", "2.00", "Broken bottles spoilage"), owner.token());

        final HttpHeaders authHeaders = new HttpHeaders();
        authHeaders.setBearerAuth(owner.token());

        // Test filtering by unitOfMeasureId, direction, and type
        final ResponseEntity<byte[]> filteredCsv = restTemplate.exchange(
                "/api/reports/inventory-report?from_date=2026-01-01&to_date=2026-12-31&format=CSV"
                        + "&unitOfMeasureId=" + unitId
                        + "&direction=OUT&type=ADJUSTMENT_OUT",
                org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(authHeaders),
                byte[].class
        );
        assertThat(filteredCsv.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(filteredCsv.getHeaders().getContentType().toString()).contains("text/csv");
        final String csv = new String(filteredCsv.getBody());
        assertThat(csv).contains("Broken bottles spoilage");
        assertThat(csv).doesNotContain("Surplus stock receipt");

        // Test PDF export with filters
        final ResponseEntity<byte[]> filteredPdf = restTemplate.exchange(
                "/api/reports/inventory-report?from_date=2026-01-01&to_date=2026-12-31&format=PDF"
                        + "&unitOfMeasureId=" + unitId
                        + "&direction=OUT&type=ADJUSTMENT_OUT",
                org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(authHeaders),
                byte[].class
        );
        assertThat(filteredPdf.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(filteredPdf.getHeaders().getContentType().toString()).contains("application/pdf");
        assertThat(new String(filteredPdf.getBody())).startsWith("%PDF-1.4");
    }
}
