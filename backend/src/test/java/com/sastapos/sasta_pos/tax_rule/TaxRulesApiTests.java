package com.sastapos.sasta_pos.tax_rule;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.sastapos.sasta_pos.auth.support.TestDataFactory;
import com.sastapos.sasta_pos.store.support.StoreApiTestBase;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.user.UserRole;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class TaxRulesApiTests extends StoreApiTestBase {

    private static final String URL = "/api/tax-rules";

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
    void shouldSeedStatutoryTaxRules() {
        final List<TaxRule> rules = taxRuleRepository.findAll();
        assertThat(rules).isNotEmpty();

        final TaxRule gst18 = taxRuleRepository.findByCodeIgnoreCase("GST_STD_18").orElse(null);
        assertThat(gst18).isNotNull();
        assertThat(gst18.getRate()).isEqualByComparingTo("18.0000");
        assertThat(gst18.getTaxType()).isEqualTo("SALES_TAX");
        assertThat(gst18.getEffectiveFrom().toString()).isEqualTo("2023-02-14");
        assertThat(gst18.getEffectiveTo()).isNull();

        final TaxRule further4 = taxRuleRepository.findByCodeIgnoreCase("FURTHER_TAX_4").orElse(null);
        assertThat(further4).isNotNull();
        assertThat(further4.getRate()).isEqualByComparingTo("4.0000");
        assertThat(further4.getTaxType()).isEqualTo("FURTHER_TAX");
        assertThat(further4.getAppliesToUnregisteredOnly()).isTrue();

        final TaxRule extraTax = taxRuleRepository.findByCodeIgnoreCase("EXTRA_TAX_2").orElse(null);
        assertThat(extraTax).isNotNull();
        assertThat(extraTax.getRate()).isEqualByComparingTo("2.0000");
        assertThat(extraTax.getTaxType()).isEqualTo("EXTRA_TAX");

        final TaxRule wht11th = taxRuleRepository.findByCodeIgnoreCase("ST_WHT_11TH_SCHED").orElse(null);
        assertThat(wht11th).isNotNull();
        assertThat(wht11th.getRate()).isEqualByComparingTo("3.6000");
        assertThat(wht11th.getTaxType()).isEqualTo("SALES_TAX_WITHHOLDING");
        assertThat(wht11th.getAppliesToWithholdingAgentsOnly()).isTrue();

        final TaxRule whtCoAtl = taxRuleRepository.findByCodeIgnoreCase("WHT_SEC153_CO_ATL").orElse(null);
        assertThat(whtCoAtl).isNotNull();
        assertThat(whtCoAtl.getRate()).isEqualByComparingTo("5.0000");
        assertThat(whtCoAtl.getTaxpayerCategory()).isEqualTo("COMPANY");

        final TaxRule whtCoNonAtl = taxRuleRepository.findByCodeIgnoreCase("WHT_SEC153_CO_NON_ATL").orElse(null);
        assertThat(whtCoNonAtl).isNotNull();
        assertThat(whtCoNonAtl.getRate()).isEqualByComparingTo("10.0000");
        assertThat(whtCoNonAtl.getTaxpayerCategory()).isEqualTo("COMPANY");

        final TaxRule whtIndAtl = taxRuleRepository.findByCodeIgnoreCase("WHT_SEC153_IND_ATL").orElse(null);
        assertThat(whtIndAtl).isNotNull();
        assertThat(whtIndAtl.getRate()).isEqualByComparingTo("5.5000");
        assertThat(whtIndAtl.getTaxpayerCategory()).isEqualTo("INDIVIDUAL");

        final TaxRule whtIndNonAtl = taxRuleRepository.findByCodeIgnoreCase("WHT_SEC153_IND_NON_ATL").orElse(null);
        assertThat(whtIndNonAtl).isNotNull();
        assertThat(whtIndNonAtl.getRate()).isEqualByComparingTo("11.0000");
        assertThat(whtIndNonAtl.getTaxpayerCategory()).isEqualTo("INDIVIDUAL");

        final TaxRule whtFmcg = taxRuleRepository.findByCodeIgnoreCase("WHT_SEC153_FMCG_DIST").orElse(null);
        assertThat(whtFmcg).isNotNull();
        assertThat(whtFmcg.getRate()).isEqualByComparingTo("2.0000");
    }

    @Test
    void shouldReturnActiveTaxRulesForCurrentEndpoint() {
        final String token = signupRegularUser();
        final ResponseEntity<String> response = getJson(URL + "/current", token);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        final List<String> codes = JsonPath.read(response.getBody(), "$[*].code");
        assertThat(codes).contains(
                "GST_STD_18",
                "FURTHER_TAX_4",
                "EXTRA_TAX_2",
                "ST_WHT_11TH_SCHED",
                "WHT_SEC153_CO_ATL",
                "WHT_SEC153_CO_NON_ATL",
                "WHT_SEC153_IND_ATL",
                "WHT_SEC153_IND_NON_ATL",
                "WHT_SEC153_FMCG_DIST"
        );
    }

    @Test
    void shouldFilterTaxRulesByEffectiveDateRange() {
        final String token = signupRegularUser();

        // As of 2021-01-01: 11th schedule (from 2020) is effective, GST 18% (from 2023) is not yet effective
        final ResponseEntity<String> res2021 = getJson(URL + "?asOf=2021-01-01", token);
        assertThat(res2021.getStatusCode()).isEqualTo(HttpStatus.OK);
        final List<String> codes2021 = JsonPath.read(res2021.getBody(), "$[*].code");
        assertThat(codes2021).contains("ST_WHT_11TH_SCHED");
        assertThat(codes2021).doesNotContain("GST_STD_18", "FURTHER_TAX_4", "WHT_SEC153_CO_ATL");

        // As of 2023-08-01: GST 18% and Further Tax 4% are effective, Section 153 2024 rules not yet
        final ResponseEntity<String> res2023 = getJson(URL + "?asOf=2023-08-01", token);
        assertThat(res2023.getStatusCode()).isEqualTo(HttpStatus.OK);
        final List<String> codes2023 = JsonPath.read(res2023.getBody(), "$[*].code");
        assertThat(codes2023).contains("GST_STD_18", "FURTHER_TAX_4", "EXTRA_TAX_2", "ST_WHT_11TH_SCHED");
        assertThat(codes2023).doesNotContain("WHT_SEC153_CO_ATL");
    }

    @Test
    void shouldRejectWriteOperationsForNonAdmin() {
        final String userToken = signupRegularUser();
        final TaxRule gst = taxRuleRepository.findByCodeIgnoreCase("GST_STD_18").orElseThrow();

        // POST rejected
        final String createJson = """
                {
                    "code": "CUSTOM_RULE",
                    "name": "Custom",
                    "taxType": "SALES_TAX",
                    "rate": 10.0,
                    "effectiveFrom": "2024-01-01"
                }
                """;
        final ResponseEntity<String> postRes = postJson(URL, createJson, userToken);
        assertThat(postRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // PATCH rejected
        final String patchJson = """
                {"rate": 19.0}
                """;
        final ResponseEntity<String> patchRes = patchJson(URL + "/" + gst.getId(), patchJson, userToken);
        assertThat(patchRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // DELETE rejected
        final ResponseEntity<String> delRes = deleteJson(URL + "/" + gst.getId(), userToken);
        assertThat(delRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldAllowGlobalAdminToCreateAndManageTaxRule() {
        final String adminToken = signupGlobalAdmin();

        final String createJson = """
                {
                    "code": "PROV_PUNJAB_16",
                    "name": "Punjab Provincial Services Tax (16%)",
                    "taxType": "PROVINCIAL_SALES_TAX",
                    "rate": 16.0000,
                    "calculationBasis": "VALUE",
                    "effectiveFrom": "2024-01-01",
                    "jurisdiction": "PUNJAB_PRA"
                }
                """;

        final ResponseEntity<String> createRes = postJson(URL, createJson, adminToken);
        assertThat(createRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        final String id = JsonPath.read(createRes.getBody(), "$.id");
        assertThat(JsonPath.<String>read(createRes.getBody(), "$.code")).isEqualTo("PROV_PUNJAB_16");

        // Update effective date range
        final String patchJson = """
                {"effectiveTo": "2026-12-31"}
                """;
        final ResponseEntity<String> patchRes = patchJson(URL + "/" + id, patchJson, adminToken);
        assertThat(patchRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(JsonPath.<String>read(patchRes.getBody(), "$.effectiveTo")).isEqualTo("2026-12-31");

        // Delete
        final ResponseEntity<String> delRes = deleteJson(URL + "/" + id, adminToken);
        assertThat(delRes.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    @Test
    void shouldRejectInvalidDateRangeOnTaxRule() {
        final String adminToken = signupGlobalAdmin();

        final String invalidDates = """
                {
                    "code": "INVALID_DATES",
                    "name": "Invalid Dates Rule",
                    "taxType": "SALES_TAX",
                    "rate": 15.0000,
                    "effectiveFrom": "2025-01-01",
                    "effectiveTo": "2024-01-01"
                }
                """;

        final ResponseEntity<String> res = postJson(URL, invalidDates, adminToken);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(res.getBody()).contains("effectiveTo must be >= effectiveFrom");
    }

}

