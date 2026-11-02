package com.sastapos.sasta_pos.units_of_measure;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.sastapos.sasta_pos.auth.support.TestDataFactory;
import com.sastapos.sasta_pos.store.support.StoreApiTestBase;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class ListUnitsOfMeasureApiTests extends StoreApiTestBase {

    private static final String URL = "/api/units-of-measure";

    private String token;

    private ResponseEntity<String> list(final String query) {
        if (token == null) {
            token = signupAndGetToken(TestDataFactory.personName(), TestDataFactory.uniqueEmail(),
                    TestDataFactory.validPassword());
        }
        return getJson(URL + (query.isEmpty() ? "" : "?" + query), token);
    }

    private List<String> codes(final ResponseEntity<String> response) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return JsonPath.read(response.getBody(), "$.content[*].code");
    }

    @Test
    void shouldReturnPagedEnvelopeSortedByNameAscendingByDefault() {
        final ResponseEntity<String> response = list("");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((Integer) JsonPath.read(response.getBody(), "$.page")).isZero();
        assertThat((Integer) JsonPath.read(response.getBody(), "$.size")).isEqualTo(20);
        assertThat(((Number) JsonPath.read(response.getBody(), "$.totalElements")).longValue()).isGreaterThanOrEqualTo(30);
        assertThat((Integer) JsonPath.read(response.getBody(), "$.totalPages")).isGreaterThanOrEqualTo(2);
        assertThat(JsonPath.<String>read(response.getBody(), "$.content[0].id")).isNotBlank();
        assertThat(JsonPath.<String>read(response.getBody(), "$.content[0].name")).isNotBlank();
        assertThat(JsonPath.<String>read(response.getBody(), "$.content[0].code")).isNotBlank();
        assertThat(JsonPath.<String>read(response.getBody(), "$.content[0].dateCreated")).isNotBlank();
        assertThat(JsonPath.<String>read(response.getBody(), "$.content[0].lastUpdated")).isNotBlank();
    }

    @Test
    void shouldReturnEmptyPageWhenNoUnitsMatch() {
        final ResponseEntity<String> response = list("search=nomatch_does_not_exist");

        assertThat(codes(response)).isEmpty();
        assertThat((Integer) JsonPath.read(response.getBody(), "$.totalPages")).isZero();
        assertThat(((Number) JsonPath.read(response.getBody(), "$.totalElements")).longValue()).isZero();
    }

    @Test
    void shouldSearchByNameOrCodeCaseInsensitively() {
        assertThat(codes(list("search=KILO"))).contains("kg", "alt_kg");
        assertThat(codes(list("search=PCS"))).contains("pcs");
        assertThat(codes(list("search=nomatch"))).isEmpty();
    }

    @Test
    void shouldTreatLikeWildcardsInSearchLiterally() {
        assertThat(codes(list("search=%25"))).isEmpty();
        assertThat(codes(list("search=_"))).contains("alt_kg", "sq_ft", "sq_m", "sq_yd", "k_unit");
    }

    @Test
    void shouldFilterByNameCodeActiveAndAllowsFraction() {
        assertThat(codes(list("code=dz"))).containsExactly("dz");
        assertThat(codes(list("name=Kilogram"))).contains("kg", "alt_kg");
        assertThat(codes(list("isActive=true"))).isNotEmpty();
        assertThat(codes(list("allowsFraction=false&size=100"))).contains("pcs", "dz", "pack", "pair", "set");
        assertThat(codes(list("allowsFraction=true"))).contains("kg", "l", "m", "g");
        assertThat(codes(list("isFbrStandard=true"))).hasSize(20); // first page of 30 items
        assertThat(codes(list("isFbrStandard=false"))).isNotEmpty();
    }

    @Test
    void shouldFilterByDateRanges() {
        assertThat(codes(list("createdFrom=2000-01-01T00:00:00Z&createdTo=2999-01-01T00:00:00Z"))).isNotEmpty();
        assertThat(codes(list("createdFrom=2999-01-01T00:00:00Z"))).isEmpty();
        assertThat(codes(list("updatedTo=2000-01-01T00:00:00Z"))).isEmpty();
        assertThat(codes(list("updatedFrom=2000-01-01T00:00:00Z"))).isNotEmpty();
    }

    @Test
    void shouldRejectInvertedDateRanges() {
        assertErrorResponse(list("createdFrom=2030-01-01T00:00:00Z&createdTo=2020-01-01T00:00:00Z"),
                HttpStatus.BAD_REQUEST);
        assertErrorResponse(list("updatedFrom=2030-01-01T00:00:00Z&updatedTo=2020-01-01T00:00:00Z"),
                HttpStatus.BAD_REQUEST);
    }

    @Test
    void shouldSortByAnySupportedFieldInEitherDirection() {
        final List<String> byNameAsc = codes(list("sortBy=name&sortDir=asc&size=5"));
        final List<String> byNameDesc = codes(list("sortBy=name&sortDir=desc&size=5"));
        assertThat(byNameAsc).isNotEqualTo(byNameDesc);

        final List<String> byCodeAsc = codes(list("sortBy=code&sortDir=asc&size=5"));
        final List<String> byCodeDesc = codes(list("sortBy=code&sortDir=DESC&size=5"));
        assertThat(byCodeAsc).isNotEqualTo(byCodeDesc);
    }

    @Test
    void shouldRejectUnknownSortFieldAndDirection() {
        assertErrorResponse(list("sortBy=bogus"), HttpStatus.BAD_REQUEST);
        assertErrorResponse(list("sortDir=sideways"), HttpStatus.BAD_REQUEST);
    }

    @Test
    void shouldPaginate() {
        final ResponseEntity<String> first = list("size=5&page=0&sortBy=code&sortDir=asc");
        final List<String> firstPageCodes = codes(first);
        assertThat(firstPageCodes).hasSize(5);
        assertThat((Integer) JsonPath.read(first.getBody(), "$.page")).isZero();
        assertThat((Integer) JsonPath.read(first.getBody(), "$.size")).isEqualTo(5);
        assertThat((Integer) JsonPath.read(first.getBody(), "$.totalPages")).isGreaterThanOrEqualTo(6);

        final ResponseEntity<String> second = list("size=5&page=1&sortBy=code&sortDir=asc");
        final List<String> secondPageCodes = codes(second);
        assertThat(secondPageCodes).hasSize(5);
        assertThat(secondPageCodes).doesNotContainAnyElementsOf(firstPageCodes);

        assertThat(codes(list("size=5&page=100"))).isEmpty();
    }

    @Test
    void shouldCapPageSizeAndRejectInvalidPaging() {
        final ResponseEntity<String> capped = list("size=1000");
        assertThat(capped.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((Integer) JsonPath.read(capped.getBody(), "$.size")).isEqualTo(100);

        assertErrorResponse(list("page=-1"), HttpStatus.BAD_REQUEST);
        assertErrorResponse(list("size=0"), HttpStatus.BAD_REQUEST);
    }

    @Test
    void shouldRejectUnauthenticatedRequests() {
        assertThat(restTemplate.getForEntity(URL, String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(getJson(URL, "not-a-valid-token").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldAllowAnyAuthenticatedRoleWithOrWithoutStore() {
        final StoreOwner owner = createStore();
        final String cashier = signupCashierAttachedToStore(owner.storeId());
        final String storeless = signupAndGetToken(TestDataFactory.personName(),
                TestDataFactory.uniqueEmail(), TestDataFactory.validPassword());

        for (final String t : List.of(owner.token(), cashier, storeless)) {
            assertThat(codes(getJson(URL, t))).isNotEmpty();
        }
    }

}
