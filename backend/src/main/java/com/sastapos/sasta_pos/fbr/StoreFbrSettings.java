package com.sastapos.sasta_pos.fbr;

import com.sastapos.sasta_pos.customer.Customer;
import com.sastapos.sasta_pos.store.Store;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "store_fbr_settings")
@Getter
@Setter
public class StoreFbrSettings {

    @Id
    @GeneratedValue
    @UuidGenerator
    @Column(nullable = false, updatable = false)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id", nullable = false, unique = true)
    private Store store;

    @Column(name = "registration_status", nullable = false, length = 50)
    private String registrationStatus = "UNREGISTERED";

    @Column(name = "reporting_enabled", nullable = false)
    private Boolean reportingEnabled = false;

    @Column(nullable = false, length = 50)
    private String environment = "SANDBOX";

    @Column(name = "integration_provider", nullable = false, length = 100)
    private String integrationProvider = "DIRECT_FBR";

    @Column(name = "business_activity", length = 100)
    private String businessActivity;

    @Column(length = 100)
    private String sector;

    @Column(name = "onboarding_status", nullable = false, length = 50)
    private String onboardingStatus = "NOT_STARTED";

    @Column(name = "onboarding_step", nullable = false)
    private Integer onboardingStep = 1;

    @Column(name = "assigned_scenario_ids", length = 255)
    private String assignedScenarioIds = DEFAULT_SCENARIOS;

    /** FBR retail sandbox scenarios: SN026/27/28 (sale to end consumer by retailers) and SN008. */
    public static final String DEFAULT_SCENARIOS = "SN026,SN027,SN028,SN008";

    @Column(name = "seller_province_code", nullable = false, length = 10)
    private String sellerProvinceCode = "PB";

    @Column(name = "default_sale_type_id", length = 100)
    private String defaultSaleTypeId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "default_customer_id")
    private Customer defaultCustomer;

    @Column(name = "config_version", nullable = false)
    private Integer configVersion = 1;

    @Column(name = "dispatch_generation", nullable = false)
    private Long dispatchGeneration = 1L;

    @Column(name = "last_disable_config_version")
    private Integer lastDisableConfigVersion;

    @Column(name = "readiness_checks_json", columnDefinition = "text")
    private String readinessChecksJson;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now();

}

