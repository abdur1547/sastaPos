package com.sastapos.sasta_pos.units_of_measure;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.sastapos.sasta_pos.auth.support.TestDataFactory;
import com.sastapos.sasta_pos.store.support.StoreApiTestBase;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.user.UserRole;
import java.util.List;
import java.util.Map;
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
    void shouldSeedExactlyFbrDigitalInvoicingUnits() {
        final List<UnitsOfMeasure> units = unitsOfMeasureRepository.findAll();

        assertThat(units).hasSize(29);
        assertThat(units).allSatisfy(unit -> {
            assertThat(unit.getFbrUomCode()).startsWith("U1000");
            assertThat(unit.getFbrUomDescription()).isNotBlank();
        });

        // fbr_uom_description is sent to FBR as "uoM" and must match FBR's spelling exactly.
        final Map<String, String> expected = Map.of(
                "pcs", "U1000069:Pieces",
                "kg", "U1000013:KG",
                "g", "U1000059:Gram",
                "l", "U1000009:Liter",
                "40kg", "U1000008:40KG",
                "mt", "U1000003:MT",
                "pack", "U1000071:Packs",
                "dz", "U1000057:Dozen",
                "bl", "U1000004:Bill of lading");
        for (final Map.Entry<String, String> entry : expected.entrySet()) {
            final UnitsOfMeasure unit = unitsOfMeasureRepository.findByCodeIgnoreCase(entry.getKey()).orElseThrow();
            assertThat(unit.getFbrUomCode() + ":" + unit.getFbrUomDescription()).isEqualTo(entry.getValue());
        }
    }

    @Test
    void shouldNotHaveAnyPackagingOrAliasUnits() {
        for (final String code : List.of("bag", "box", "ctn", "btl", "ml", "pkt", "ctn-24", "bag-50kg", "tin-16l", "box-6")) {
            assertThat(unitsOfMeasureRepository.findByCodeIgnoreCase(code)).as(code).isEmpty();
        }
    }

    @Test
    void shouldRejectWriteOperationsForNonAdmin() {
        final String userToken = signupRegularUser();
        final UnitsOfMeasure pcs = unitsOfMeasureRepository.findByCodeIgnoreCase("pcs").orElseThrow();

        final ResponseEntity<String> patchRes = patchJson(URL + "/" + pcs.getId(), """
                {"name": "New Name"}
                """, userToken);
        assertThat(patchRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldNotAllowCreatingOrDeletingUnits() {
        final String adminToken = signupGlobalAdmin();
        final UnitsOfMeasure pcs = unitsOfMeasureRepository.findByCodeIgnoreCase("pcs").orElseThrow();

        final ResponseEntity<String> postRes = postJson(URL, """
                {"name": "Master Box 100", "code": "box-100"}
                """, adminToken);
        assertThat(postRes.getStatusCode().is2xxSuccessful()).isFalse();
        assertThat(unitsOfMeasureRepository.findByCodeIgnoreCase("box-100")).isEmpty();

        final ResponseEntity<String> delRes = deleteJson(URL + "/" + pcs.getId(), adminToken);
        assertThat(delRes.getStatusCode().is2xxSuccessful()).isFalse();
        assertThat(unitsOfMeasureRepository.findById(pcs.getId())).isPresent();
    }

    @Test
    void shouldAllowGlobalAdminToRenameAndToggleFlagsButNotFbrFields() {
        final String adminToken = signupGlobalAdmin();
        final UnitsOfMeasure dz = unitsOfMeasureRepository.findByCodeIgnoreCase("dz").orElseThrow();
        final String originalName = dz.getName();
        try {
            final ResponseEntity<String> res = patchJson(URL + "/" + dz.getId(), """
                    {"name": "Darjan", "allowsFraction": true}
                    """, adminToken);
            assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(JsonPath.<String>read(res.getBody(), "$.name")).isEqualTo("Darjan");
            assertThat(JsonPath.<Boolean>read(res.getBody(), "$.allowsFraction")).isTrue();
            assertThat(JsonPath.<String>read(res.getBody(), "$.fbrUomDescription")).isEqualTo("Dozen");
        } finally {
            final UnitsOfMeasure restore = unitsOfMeasureRepository.findById(dz.getId()).orElseThrow();
            restore.setName(originalName);
            restore.setAllowsFraction(false);
            unitsOfMeasureRepository.save(restore);
        }
    }

}
