package com.sastapos.sasta_pos.vendor;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.sastapos.sasta_pos.vendor.support.VendorApiTestBase;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class CreateVendorApiTests extends VendorApiTestBase {

    @Test
    void shouldCreateVendorWithOnlyNameAndApplyDefaults() {
        final StoreOwner owner = createStore();
        final String name = uniqueName();

        final ResponseEntity<String> response = postJson(VENDORS_URL, vendorJson(name), owner.token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        final Map<String, Object> vendor = JsonPath.read(response.getBody(), "$");
        assertVendorShape(vendor);
        assertThat(vendor).containsEntry("name", name)
                .containsEntry("phoneNumber", null)
                .containsEntry("ntn", null)
                .containsEntry("strn", null)
                .containsEntry("salesTaxRegistrationStatus", "UNREGISTERED")
                .containsEntry("isWithholdingAgent", false)
                .containsEntry("atlStatus", "ACTIVE")
                .containsEntry("vendorType", "DISTRIBUTOR")
                .containsEntry("provinceCode", "PB")
                .containsEntry("status", "ACTIVE")
                .containsEntry("balanceState", "SETTLED")
                .containsEntry("storeId", owner.storeId().toString());
        assertDecimal(response.getBody(), "$.accountBalance", "0");
        assertDecimal(response.getBody(), "$.balanceAmount", "0");
        assertThat((String) vendor.get("createdAt")).isNotBlank();
        assertThat(vendorRepository.count()).isEqualTo(1);
    }

    @Test
    void shouldCreateVendorWithAllFieldsAndTrimValues() {
        final StoreOwner owner = createStore();
        final String phone = uniquePhone();

        final String body = vendorJson("  Super Supplier  ", "  " + phone + "  ", " 1234567-8 ",
                " 9876543-2 ", "REGISTERED", " 123 Main St ");
        final ResponseEntity<String> response = postJson(VENDORS_URL, body, owner.token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        final Map<String, Object> vendor = JsonPath.read(response.getBody(), "$");
        assertThat(vendor).containsEntry("name", "Super Supplier")
                .containsEntry("phoneNumber", phone)
                .containsEntry("ntn", "1234567-8")
                .containsEntry("strn", "9876543-2")
                .containsEntry("salesTaxRegistrationStatus", "REGISTERED")
                .containsEntry("address", "123 Main St");
    }

    @Test
    void shouldRejectBlankName() {
        final StoreOwner owner = createStore();
        final ResponseEntity<String> response = postJson(VENDORS_URL, vendorJson("   "), owner.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void shouldRejectDuplicateNameInSameStore() {
        final StoreOwner owner = createStore();
        final String name = uniqueName();
        createVendor(owner.token(), vendorJson(name));

        final ResponseEntity<String> response = postJson(VENDORS_URL, vendorJson(name.toLowerCase()), owner.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void shouldAllowSameNameInDifferentStore() {
        final StoreOwner owner1 = createStore();
        final StoreOwner owner2 = createStore();
        final String name = uniqueName();

        createVendor(owner1.token(), vendorJson(name));
        final ResponseEntity<String> response = postJson(VENDORS_URL, vendorJson(name), owner2.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void shouldRejectDuplicatePhoneAcrossVendors() {
        final StoreOwner owner1 = createStore();
        final StoreOwner owner2 = createStore();
        final String phone = uniquePhone();

        createVendor(owner1.token(), vendorJson(uniqueName(), phone, null, null, "UNREGISTERED", null));
        final ResponseEntity<String> response = postJson(VENDORS_URL,
                vendorJson(uniqueName(), phone, null, null, "UNREGISTERED", null), owner2.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void shouldRequireStrnWhenSalesTaxRegistrationStatusIsRegistered() {
        final StoreOwner owner = createStore();
        final String bodyWithoutStrn = vendorJson(uniqueName(), null, null, "", "REGISTERED", null);
        final ResponseEntity<String> response = postJson(VENDORS_URL, bodyWithoutStrn, owner.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void shouldAllowUnregisteredWithoutStrn() {
        final StoreOwner owner = createStore();
        final String body = vendorJson(uniqueName(), null, null, null, "UNREGISTERED", null);
        final ResponseEntity<String> response = postJson(VENDORS_URL, body, owner.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void shouldRejectUnauthorized() {
        final ResponseEntity<String> response = postJson(VENDORS_URL, vendorJson(uniqueName()), null);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void shouldCreateVendorWithWithholdingProfile() {
        final StoreOwner owner = createStore();
        final String body = """
                {
                    "name": "Unilever Pakistan",
                    "salesTaxRegistrationStatus": "REGISTERED",
                    "strn": "01-01-9805-001-91",
                    "ntn": "0801234-5",
                    "isWithholdingAgent": true,
                    "atlStatus": "ACTIVE",
                    "vendorType": "MANUFACTURER",
                    "provinceCode": "SD",
                    "address": "Karachi"
                }
                """;
        final ResponseEntity<String> response = postJson(VENDORS_URL, body, owner.token());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        final Map<String, Object> vendor = JsonPath.read(response.getBody(), "$");
        assertVendorShape(vendor);
        assertThat(vendor).containsEntry("name", "Unilever Pakistan")
                .containsEntry("salesTaxRegistrationStatus", "REGISTERED")
                .containsEntry("strn", "01-01-9805-001-91")
                .containsEntry("ntn", "0801234-5")
                .containsEntry("isWithholdingAgent", true)
                .containsEntry("atlStatus", "ACTIVE")
                .containsEntry("vendorType", "MANUFACTURER")
                .containsEntry("provinceCode", "SD");
    }

    @Test
    void shouldRejectInvalidNtn() {
        final StoreOwner owner = createStore();
        final String body = """
                {"name": "Bad Ntn", "ntn": "123"}""";
        final ResponseEntity<String> response = postJson(VENDORS_URL, body, owner.token());
        assertErrorMessage(response, HttpStatus.BAD_REQUEST, "Invalid NTN format '123'. Expected 7-8 numeric digits (e.g. 1234567-8)");
    }

    @Test
    void shouldRejectInvalidStrn() {
        final StoreOwner owner = createStore();
        final String body = """
                {"name": "Bad Strn", "strn": "123"}""";
        final ResponseEntity<String> response = postJson(VENDORS_URL, body, owner.token());
        assertErrorMessage(response, HttpStatus.BAD_REQUEST, "Invalid STRN format '123'. Expected 7 to 13 digits (e.g. 9876543-2 or 3277876123456)");
    }

    @Test
    void shouldRejectInvalidProvinceCode() {
        final StoreOwner owner = createStore();
        final String body = """
                {"name": "Bad Province", "provinceCode": "INVALID"}""";
        final ResponseEntity<String> response = postJson(VENDORS_URL, body, owner.token());
        assertErrorMessage(response, HttpStatus.BAD_REQUEST, "Invalid province code 'INVALID'");
    }

}

