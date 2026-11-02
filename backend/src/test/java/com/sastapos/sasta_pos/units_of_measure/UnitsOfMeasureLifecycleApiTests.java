package com.sastapos.sasta_pos.units_of_measure;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.sastapos.sasta_pos.auth.support.TestDataFactory;
import com.sastapos.sasta_pos.store.support.StoreApiTestBase;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.user.UserRole;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class UnitsOfMeasureLifecycleApiTests extends StoreApiTestBase {

    private static final String URL = "/api/units-of-measure";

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
    void shouldSeedThe30StatutoryFbrUnitsOfMeasure() {
        final List<UnitsOfMeasure> statutory = unitsOfMeasureRepository.findAll().stream()
                .filter(u -> Boolean.TRUE.equals(u.getIsFbrStandard()))
                .toList();

        assertThat(statutory).hasSize(30);

        final Map<String, String> expectedCodes = Map.of(
                "pcs", "U1000069",
                "kg", "U1000013",
                "l", "U1000009",
                "40kg", "U1000008",
                "bag", "U1000012",
                "mt", "U1000003",
                "pack", "U1000071",
                "dz", "U1000057"
        );

        for (final Map.Entry<String, String> entry : expectedCodes.entrySet()) {
            final UnitsOfMeasure unit = unitsOfMeasureRepository.findByCodeIgnoreCase(entry.getKey()).orElse(null);
            assertThat(unit).isNotNull();
            assertThat(unit.getFbrUomCode()).isEqualTo(entry.getValue());
            assertThat(unit.getIsFbrStandard()).isTrue();
            assertThat(unit.getBaseUnit()).isNull();
            assertThat(unit.getConversionFactor()).isEqualByComparingTo("1.000000");
        }
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void shouldSeedWholesalePackagingConversionsWithValidBaseUnits() {
        final UnitsOfMeasure ctn24 = unitsOfMeasureRepository.findByCodeIgnoreCase("ctn-24").orElse(null);
        assertThat(ctn24).isNotNull();
        assertThat(ctn24.getIsFbrStandard()).isFalse();
        assertThat(ctn24.getConversionFactor()).isEqualByComparingTo("24.000000");
        assertThat(ctn24.getBaseUnit()).isNotNull();
        assertThat(ctn24.getBaseUnit().getCode()).isEqualTo("pcs");
        assertThat(ctn24.getFbrUomCode()).isEqualTo("U1000069");
        assertThat(ctn24.getFbrUomDescription()).isEqualTo("Pieces");

        final UnitsOfMeasure bag50kg = unitsOfMeasureRepository.findByCodeIgnoreCase("bag-50kg").orElse(null);
        assertThat(bag50kg).isNotNull();
        assertThat(bag50kg.getIsFbrStandard()).isFalse();
        assertThat(bag50kg.getConversionFactor()).isEqualByComparingTo("50.000000");
        assertThat(bag50kg.getBaseUnit()).isNotNull();
        assertThat(bag50kg.getBaseUnit().getCode()).isEqualTo("kg");
        assertThat(bag50kg.getFbrUomCode()).isEqualTo("U1000013");
        assertThat(bag50kg.getFbrUomDescription()).isEqualTo("KG");

        final UnitsOfMeasure tin16l = unitsOfMeasureRepository.findByCodeIgnoreCase("tin-16l").orElse(null);
        assertThat(tin16l).isNotNull();
        assertThat(tin16l.getIsFbrStandard()).isFalse();
        assertThat(tin16l.getConversionFactor()).isEqualByComparingTo("16.000000");
        assertThat(tin16l.getBaseUnit()).isNotNull();
        assertThat(tin16l.getBaseUnit().getCode()).isEqualTo("l");
        assertThat(tin16l.getFbrUomCode()).isEqualTo("U1000009");
        assertThat(tin16l.getFbrUomDescription()).isEqualTo("Liter");
    }

    @Test
    void shouldRejectWriteOperationsForNonAdmin() {
        final String userToken = signupRegularUser();
        final UnitsOfMeasure pcs = unitsOfMeasureRepository.findByCodeIgnoreCase("pcs").orElseThrow();

        // POST rejected
        final String createJson = """
                {
                    "name": "Custom Carton",
                    "code": "ctn-custom",
                    "baseUnitId": "%s",
                    "conversionFactor": 10.0
                }
                """.formatted(pcs.getId());
        final ResponseEntity<String> postRes = postJson(URL, createJson, userToken);
        assertThat(postRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // PATCH rejected
        final String patchJson = """
                {"name": "New Name"}
                """;
        final ResponseEntity<String> patchRes = patchJson(URL + "/" + pcs.getId(), patchJson, userToken);
        assertThat(patchRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // DELETE rejected
        final ResponseEntity<String> delRes = deleteJson(URL + "/" + pcs.getId(), userToken);
        assertThat(delRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldAllowGlobalAdminToCreateWholesalePackagingUnit() {
        final String adminToken = signupGlobalAdmin();
        final UnitsOfMeasure pcs = unitsOfMeasureRepository.findByCodeIgnoreCase("pcs").orElseThrow();

        final String createJson = """
                {
                    "name": "Master Box 100",
                    "code": "box-100",
                    "allowsFraction": false,
                    "baseUnitId": "%s",
                    "conversionFactor": 100.000000
                }
                """.formatted(pcs.getId());

        final ResponseEntity<String> res = postJson(URL, createJson, adminToken);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        final String createdId = JsonPath.read(res.getBody(), "$.id");
        assertThat(JsonPath.<String>read(res.getBody(), "$.code")).isEqualTo("box-100");
        assertThat(JsonPath.<String>read(res.getBody(), "$.fbrUomCode")).isEqualTo("U1000069");
        assertThat(JsonPath.<String>read(res.getBody(), "$.fbrUomDescription")).isEqualTo("Pieces");
        assertThat(JsonPath.<Boolean>read(res.getBody(), "$.isFbrStandard")).isFalse();
        assertThat(((Number) JsonPath.read(res.getBody(), "$.conversionFactor")).doubleValue()).isEqualTo(100.0);

        // Cleanup
        deleteJson(URL + "/" + createdId, adminToken);
    }

    @Test
    void shouldRejectCreatingPackagingUnitWithoutBaseUnitOrInvalidConversionFactor() {
        final String adminToken = signupGlobalAdmin();

        // Missing baseUnitId
        final String noBase = """
                {
                    "name": "Invalid Unit",
                    "code": "inv-01",
                    "conversionFactor": 10.0
                }
                """;
        final ResponseEntity<String> res1 = postJson(URL, noBase, adminToken);
        assertThat(res1.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // Zero or negative factor
        final UnitsOfMeasure pcs = unitsOfMeasureRepository.findByCodeIgnoreCase("pcs").orElseThrow();
        final String negFactor = """
                {
                    "name": "Invalid Factor Unit",
                    "code": "inv-02",
                    "baseUnitId": "%s",
                    "conversionFactor": -5.0
                }
                """.formatted(pcs.getId());
        final ResponseEntity<String> res2 = postJson(URL, negFactor, adminToken);
        assertThat(res2.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void shouldRejectDeletingStatutoryFbrBaseUnits() {
        final String adminToken = signupGlobalAdmin();
        final UnitsOfMeasure pcs = unitsOfMeasureRepository.findByCodeIgnoreCase("pcs").orElseThrow();

        final ResponseEntity<String> res = deleteJson(URL + "/" + pcs.getId(), adminToken);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(res.getBody()).contains("Statutory FBR base units cannot be deleted");
    }

    @Test
    void shouldRejectModifyingStatutoryFbrBaseUnitCriticalFields() {
        final String adminToken = signupGlobalAdmin();
        final UnitsOfMeasure pcs = unitsOfMeasureRepository.findByCodeIgnoreCase("pcs").orElseThrow();
        final UnitsOfMeasure kg = unitsOfMeasureRepository.findByCodeIgnoreCase("kg").orElseThrow();

        // Attempting to assign base unit
        final String patchBase = """
                {"baseUnitId": "%s"}
                """.formatted(kg.getId());
        final ResponseEntity<String> res1 = patchJson(URL + "/" + pcs.getId(), patchBase, adminToken);
        assertThat(res1.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // Attempting to change conversion factor
        final String patchFactor = """
                {"conversionFactor": 12.0}
                """;
        final ResponseEntity<String> res2 = patchJson(URL + "/" + pcs.getId(), patchFactor, adminToken);
        assertThat(res2.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

}
