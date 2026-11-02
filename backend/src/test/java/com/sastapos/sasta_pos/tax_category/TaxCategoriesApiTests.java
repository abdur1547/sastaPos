package com.sastapos.sasta_pos.tax_category;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.sastapos.sasta_pos.auth.support.TestDataFactory;
import com.sastapos.sasta_pos.store.support.StoreApiTestBase;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.user.UserRole;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class TaxCategoriesApiTests extends StoreApiTestBase {

    private static final String URL = "/api/tax-categories";

    private String signupGlobalAdmin() {
        final String email = TestDataFactory.uniqueEmail();
        final String token = signupAndGetToken(TestDataFactory.personName(), email, TestDataFactory.validPassword());
        final User user = requireUserByEmail(email);
        user.setRole(UserRole.GLOBAL_ADMIN);
        userRepository.save(user);
        return token;
    }

    private String signupRegularUser() {
        return signupAndGetToken(TestDataFactory.personName(), TestDataFactory.uniqueEmail(), TestDataFactory.validPassword());
    }

    @Test
    void shouldSeedStatutoryTaxCategories() {
        final List<TaxCategory> categories = taxCategoryRepository.findAll();
        assertThat(categories).isNotEmpty();

        final TaxCategory gst18 = taxCategoryRepository.findByCodeIgnoreCase("GST18").orElse(null);
        assertThat(gst18).isNotNull();
        assertThat(gst18.getRate()).isEqualTo(18.0);
        assertThat(gst18.getIsExempt()).isFalse();
        assertThat(gst18.getTaxType()).isEqualTo("SALES_TAX");
        assertThat(gst18.getScope()).isEqualTo("FEDERAL_FBR");

        final TaxCategory exempt = taxCategoryRepository.findByCodeIgnoreCase("EXEMPT").orElse(null);
        assertThat(exempt).isNotNull();
        assertThat(exempt.getRate()).isEqualTo(0.0);
        assertThat(exempt.getIsExempt()).isTrue();

        final TaxCategory further4 = taxCategoryRepository.findByCodeIgnoreCase("FURTHER4").orElse(null);
        assertThat(further4).isNotNull();
        assertThat(further4.getRate()).isEqualTo(4.0);
        assertThat(further4.getTaxType()).isEqualTo("FURTHER_TAX");

        final TaxCategory fed = taxCategoryRepository.findByCodeIgnoreCase("FED_BEV_20").orElse(null);
        assertThat(fed).isNotNull();
        assertThat(fed.getRate()).isEqualTo(20.0);
        assertThat(fed.getTaxType()).isEqualTo("FED");

        final TaxCategory pra = taxCategoryRepository.findByCodeIgnoreCase("PRA_SERVICES_16").orElse(null);
        assertThat(pra).isNotNull();
        assertThat(pra.getRate()).isEqualTo(16.0);
        assertThat(pra.getScope()).isEqualTo("PUNJAB_PRA");
    }

    @Test
    void shouldAllowStaffToQueryTaxCategories() {
        final String token = signupRegularUser();
        final ResponseEntity<String> response = getJson(URL, token);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        final List<String> codes = JsonPath.read(response.getBody(), "$[*].code");
        assertThat(codes).contains("GST18", "EXEMPT", "FURTHER4", "FED_BEV_20");
    }

    @Test
    void shouldRejectWriteOperationsForNonAdmin() {
        final String userToken = signupRegularUser();
        final TaxCategory gst18 = taxCategoryRepository.findByCodeIgnoreCase("GST18").orElseThrow();

        // POST rejected
        final String createJson = """
                {
                    "name": "Custom Tax",
                    "code": "CUST_TAX",
                    "rate": 15.0
                }
                """;
        final ResponseEntity<String> postRes = postJson(URL, createJson, userToken);
        assertThat(postRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // PATCH rejected
        final String patchJson = """
                {"rate": 19.0}
                """;
        final ResponseEntity<String> patchRes = patchJson(URL + "/" + gst18.getId(), patchJson, userToken);
        assertThat(patchRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // DELETE rejected
        final ResponseEntity<String> delRes = deleteJson(URL + "/" + gst18.getId(), userToken);
        assertThat(delRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldAllowGlobalAdminToCreateAndManageTaxCategory() {
        final String adminToken = signupGlobalAdmin();

        final String createJson = """
                {
                    "name": "Special Concessional GST 5%",
                    "code": "GST_CONC_5",
                    "rate": 5.0,
                    "calculationType": "PERCENTAGE",
                    "taxType": "SALES_TAX",
                    "scope": "FEDERAL_FBR",
                    "isExempt": false,
                    "isActive": true
                }
                """;

        final ResponseEntity<String> createRes = postJson(URL, createJson, adminToken);
        assertThat(createRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        final String id = JsonPath.read(createRes.getBody(), "$.id");
        assertThat(JsonPath.<String>read(createRes.getBody(), "$.code")).isEqualTo("GST_CONC_5");

        // Update
        final String patchJson = """
                {"rate": 6.0}
                """;
        final ResponseEntity<String> patchRes = patchJson(URL + "/" + id, patchJson, adminToken);
        assertThat(patchRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Number) JsonPath.read(patchRes.getBody(), "$.rate")).doubleValue()).isEqualTo(6.0);

        // Delete
        final ResponseEntity<String> delRes = deleteJson(URL + "/" + id, adminToken);
        assertThat(delRes.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

}

