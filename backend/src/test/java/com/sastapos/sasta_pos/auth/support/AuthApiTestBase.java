package com.sastapos.sasta_pos.auth.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.sastapos.sasta_pos.auth.PasswordResetTokenRepository;
import com.sastapos.sasta_pos.customer.CustomerRepository;
import com.sastapos.sasta_pos.ledger_entry.LedgerEntryRepository;
import com.sastapos.sasta_pos.payment.PaymentRepository;
import com.sastapos.sasta_pos.product.ProductRepository;
import com.sastapos.sasta_pos.sale.SaleRepository;
import com.sastapos.sasta_pos.sale_item.SaleItemRepository;
import com.sastapos.sasta_pos.stock_movement.StockMovementRepository;
import com.sastapos.sasta_pos.tax_category.TaxCategoryRepository;
import com.sastapos.sasta_pos.units_of_measure.UnitsOfMeasureRepository;
import com.sastapos.sasta_pos.store.StoreRepository;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.user.UserRepository;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;


/**
 * Base class for auth end-to-end specs. Boots the full application on a random port against a
 * real PostgreSQL instance (Testcontainers, same engine as production) with the schema created by
 * the same Flyway migrations that production runs. Database state is wiped before each test so
 * specs stay independent.
 *
 * <p>The JWT lifetime is shortened to 60 s via {@code properties} so specs can assert expiry
 * semantics without waiting an hour; tests reference {@link #JWT_EXPIRATION_SECONDS} instead of a
 * magic number.
 *
 * <p>The container is started once in a static block and its JDBC URL pinned via
 * {@link DynamicPropertySource} (rather than {@code @ServiceConnection}) so the datasource is
 * bound to the container's real mapped port before the connection pool initializes — required
 * under rootless Docker, where the mapped port is not reachable until the container is up.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.jwt.expiration-seconds=" + AuthApiTestBase.JWT_EXPIRATION_SECONDS)
@ActiveProfiles("test")
@Import(AuthTestConfig.class)
@AutoConfigureTestRestTemplate
@Testcontainers
public abstract class AuthApiTestBase {

    protected static final String SIGNUP_URL = "/api/auth/signup";
    protected static final String LOGIN_URL = "/api/auth/login";
    protected static final String ME_URL = "/api/auth/me";
    protected static final String LOGOUT_URL = "/api/auth/logout";
    protected static final String CHANGE_PASSWORD_URL = "/api/auth/change-password";
    protected static final String PASSWORD_RESET_REQUEST_URL = "/api/auth/password-reset/request";
    protected static final String PASSWORD_RESET_COMPLETE_URL = "/api/auth/password-reset/complete";

    protected static final long JWT_EXPIRATION_SECONDS = 60L;

    /** Fields every error payload from the error-handling starter must expose. */
    private static final String[] ERROR_PAYLOAD_FIELDS = {"code", "message"};

    @SuppressWarnings("resource") // closed by the JVM shutdown hook Testcontainers registers
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine")
            .withReuse(true);

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void postgresProperties(final DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    protected TestRestTemplate restTemplate;

    @Autowired
    protected UserRepository userRepository;

    @Autowired
    protected StoreRepository storeRepository;

    @Autowired
    protected SaleRepository saleRepository;

    @Autowired
    protected ProductRepository productRepository;

    @Autowired
    protected StockMovementRepository stockMovementRepository;

    @Autowired
    protected SaleItemRepository saleItemRepository;

    @Autowired
    protected TaxCategoryRepository taxCategoryRepository;

    @Autowired
    protected com.sastapos.sasta_pos.tax_rule.TaxRuleRepository taxRuleRepository;

    @Autowired
    protected UnitsOfMeasureRepository unitsOfMeasureRepository;

    @Autowired
    protected CustomerRepository customerRepository;

    @Autowired
    protected com.sastapos.sasta_pos.vendor.VendorRepository vendorRepository;

    @Autowired
    protected LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    protected PaymentRepository paymentRepository;

    @Autowired
    protected PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    protected com.sastapos.sasta_pos.fbr.FbrSubmissionJobRepository fbrSubmissionJobRepository;

    @Autowired
    protected com.sastapos.sasta_pos.fbr.FbrDocumentRepository fbrDocumentRepository;

    @Autowired
    protected com.sastapos.sasta_pos.fbr.FbrReportingIntentRepository fbrReportingIntentRepository;

    @Autowired
    protected com.sastapos.sasta_pos.fbr.FbrApiExchangeRepository fbrApiExchangeRepository;

    @Autowired
    protected com.sastapos.sasta_pos.fbr.FbrCredentialBindingRepository fbrCredentialBindingRepository;

    @Autowired
    protected com.sastapos.sasta_pos.sync.SyncTransactionRepository syncTransactionRepository;

    @Autowired
    protected com.sastapos.sasta_pos.tax_ledger.TaxLedgerRepository taxLedgerRepository;

    @Autowired
    protected RecordingPasswordResetNotifier passwordResetNotifier;

    protected static final Set<String> STATUTORY_TAX_CATEGORY_CODES = java.util.Set.of(
            "GST18", "THIRD_SCHED", "EIGHTH_SCHED_10", "EIGHTH_SCHED_1", "ZERO_RATED", "EXEMPT",
            "FURTHER4", "FED_BEV_20", "FED_JUICE_20", "PRA_SERVICES_16", "SRB_SERVICES_15",
            "KPRA_SERVICES_15", "BRA_SERVICES_15", "ICT_SERVICES_16"
    );

    protected static final Set<String> STATUTORY_TAX_RULE_CODES = java.util.Set.of(
            "GST_STD_18", "FURTHER_TAX_4", "EXTRA_TAX_2", "ST_WHT_11TH_SCHED", "WHT_SEC153_CO_ATL",
            "WHT_SEC153_CO_NON_ATL", "WHT_SEC153_IND_ATL", "WHT_SEC153_IND_NON_ATL", "WHT_SEC153_FMCG_DIST"
    );

    protected static final Set<String> STATUTORY_OR_PACKAGING_UOM_CODES = java.util.Set.of(
            "pcs", "kg", "g", "l", "40kg", "bag", "pack", "dz", "mt", "m",
            "pair", "set", "sq_yd", "kwh", "mmbtu", "carat", "m3", "gal",
            "alt_kg", "lb", "log", "sq_ft", "sq_m", "k_unit", "mw", "ft",
            "bbl", "num", "bl", "other",
            "ml", "cm", "box", "ctn", "btl", "roll", "sachet", "can", "pkt", "ton",
            "ctn-24", "ctn-12", "ctn-48", "ctn-36", "tin-16l", "tin-5l",
            "bag-50kg", "bag-20kg", "bag-10kg", "crate-24", "box-6"
    );

    /**
     * Wipes mutable state in FK-safe order (no ON DELETE CASCADE in the schema): children of
     * {@code users} first (stock movements, sale items, products), custom tax categories/rules/units,
     * then sales, then users, then stores (store deletion cascades to its
     * owned {@code business_settings} row via the entity's cascade=ALL + orphanRemoval).
     */
    @BeforeEach
    void resetDatabaseState() {
        fbrApiExchangeRepository.deleteAll();
        fbrCredentialBindingRepository.deleteAll();
        fbrSubmissionJobRepository.deleteAll();
        fbrDocumentRepository.deleteAll();
        fbrReportingIntentRepository.deleteAll();
        syncTransactionRepository.deleteAll();
        passwordResetTokenRepository.deleteAll();
        taxLedgerRepository.clearReversalReferences();
        taxLedgerRepository.deleteAll();
        ledgerEntryRepository.deleteAll();
        stockMovementRepository.deleteAll();
        saleItemRepository.deleteAll();
        paymentRepository.deleteAll();
        productRepository.deleteAll();
        // Clean up test-created tax categories, tax rules, and units (preserving statutory baseline)
        taxCategoryRepository.findAll().stream()
                .filter(c -> !STATUTORY_TAX_CATEGORY_CODES.contains(c.getCode()))
                .forEach(taxCategoryRepository::delete);
        taxRuleRepository.findAll().stream()
                .filter(r -> !STATUTORY_TAX_RULE_CODES.contains(r.getCode()))
                .forEach(taxRuleRepository::delete);
        unitsOfMeasureRepository.findAll().stream()
                .filter(u -> !STATUTORY_OR_PACKAGING_UOM_CODES.contains(u.getCode()))
                .forEach(u -> {
                    u.setBaseUnit(null);
                    unitsOfMeasureRepository.saveAndFlush(u);
                    unitsOfMeasureRepository.delete(u);
                });
        saleRepository.deleteAll();
        customerRepository.deleteAll();
        vendorRepository.deleteAll();
        userRepository.deleteAll();
        storeRepository.deleteAll();
        passwordResetNotifier.reset();
    }

    // ---------- HTTP helpers ----------

    protected ResponseEntity<String> postJson(final String url, final String jsonBody) {
        return postJson(url, jsonBody, null);
    }

    protected ResponseEntity<String> postJson(final String url, final String jsonBody,
            final String bearerToken) {
        return restTemplate.exchange(url, HttpMethod.POST,
                new HttpEntity<>(jsonBody, jsonHeaders(bearerToken)), String.class);
    }

    protected ResponseEntity<String> getJson(final String url, final String bearerToken) {
        final HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(bearerToken);
        return restTemplate.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private HttpHeaders jsonHeaders(final String bearerToken) {
        final HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (bearerToken != null) {
            headers.setBearerAuth(bearerToken);
        }
        return headers;
    }

    // ---------- Request body builders ----------

    protected static String signupJson(final String name, final String email, final String password) {
        return """
                {"name": "%s", "email": "%s", "password": "%s"}""".formatted(name, email, password);
    }

    protected static String loginJson(final String email, final String password) {
        return """
                {"email": "%s", "password": "%s"}""".formatted(email, password);
    }

    // ---------- Flow helpers ----------

    protected String signupAndGetToken(final String name, final String email, final String password) {
        final ResponseEntity<String> response = postJson(SIGNUP_URL, signupJson(name, email, password));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return JsonPath.read(response.getBody(), "$.accessToken");
    }

    protected User requireUserByEmail(final String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new AssertionError("Expected user to exist: " + email));
    }

    // ---------- Assertion helpers ----------

    /**
     * Business errors carry the exact message thrown by the service layer, in a structured
     * {@code {code, message, status}} error payload that leaks no stack trace or internal detail.
     */
    protected void assertErrorMessage(final ResponseEntity<String> response, final HttpStatus status,
            final String expectedMessage) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        final Map<String, Object> error = JsonPath.read(response.getBody(), "$");
        assertThat(error).containsKeys(ERROR_PAYLOAD_FIELDS);
        assertThat(error.get("message")).isEqualTo(expectedMessage);
        assertThat(error.keySet()).noneMatch(k -> k.toLowerCase().contains("stacktrace")
                || k.toLowerCase().contains("trace") || k.toLowerCase().contains("exception"));
    }

    /**
     * Validation/contract errors: assert status and that the payload is a structured error object
     * containing a code and a message (field-level detail may also be present).
     */
    protected void assertErrorResponse(final ResponseEntity<String> response, final HttpStatus status) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        final Map<String, Object> error = JsonPath.read(response.getBody(), "$");
        assertThat(error).containsKeys(ERROR_PAYLOAD_FIELDS);
        assertThat((String) error.get("code")).isNotBlank();
    }

    /**
     * Structural guard: no response payload may ever expose credential material, regardless of how
     * the DTO evolves. Scans every JSON key, so a future {@code passwordHash} field can't slip out.
     */
    protected static void assertNoSensitiveData(final String responseBody) {
        assertThat(responseBody).isNotNull();
        final Map<String, Object> payload = JsonPath.read(responseBody, "$");
        assertNoSensitiveKeys(payload);
    }

    private static void assertNoSensitiveKeys(final Map<String, Object> node) {
        for (final Map.Entry<String, Object> entry : node.entrySet()) {
            assertThat(entry.getKey().toLowerCase())
                    .as("response must not expose credential field '%s'", entry.getKey())
                    .doesNotContain("password");
            if (entry.getValue() instanceof Map<?, ?> nested) {
                @SuppressWarnings("unchecked")
                final Map<String, Object> nestedMap = (Map<String, Object>) nested;
                assertNoSensitiveKeys(nestedMap);
            }
        }
    }

}
