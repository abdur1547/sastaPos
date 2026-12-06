package com.sastapos.sasta_pos.store;

import com.sastapos.sasta_pos.business_setting.BusinessSetting;
import com.sastapos.sasta_pos.product.Product;
import com.sastapos.sasta_pos.sale.Sale;
import com.sastapos.sasta_pos.stock_movement.StockMovement;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.util.TaxValidator;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Pattern;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;


@Entity
@Table(name = "Stores")
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
public class Store {

    @Id
    @Column(nullable = false, updatable = false)
    @GeneratedValue
    @UuidGenerator
    private UUID id;

    @Column(nullable = false)
    private String name;

    /** Optional: stores that are not registered with FBR have no NTN. */
    @Column(unique = true)
    @Pattern(regexp = TaxValidator.NTN_PATTERN, message = "ntn " + TaxValidator.NTN_MESSAGE)
    private String ntn;

    @Column(columnDefinition = "text")
    private String address;

    @Column(nullable = false)
    private String currencyCode;

    @Column(nullable = false)
    private String timezone;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private RowStatus status;

    @Column
    @Pattern(regexp = TaxValidator.STRN_PATTERN, message = "strn " + TaxValidator.STRN_MESSAGE)
    private String strn;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private com.sastapos.sasta_pos.vendor.TaxRegistrationStatus salesTaxRegistrationStatus = com.sastapos.sasta_pos.vendor.TaxRegistrationStatus.UNREGISTERED;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private TaxpayerCategory taxpayerCategory = TaxpayerCategory.INDIVIDUAL;

    @Column(nullable = false, length = 10)
    private String sellerProvinceCode = "PB";

    @Column(nullable = false)
    private Boolean isWithholdingAgent = false;

    /**
     * True once the store has completed FBR activation. Permanent: pausing live reporting to FBR
     * does not unregister the store.
     */
    @ColumnDefault("false")
    @Column(nullable = false)
    private Boolean fbrRegistered = false;

    /**
     * Read-only mirror of {@code store_fbr_settings.reporting_enabled} (whether new sales are sent
     * to FBR). Kept here because stores sync to every device, so checkout can snapshot it offline.
     * Only {@code StoreFbrSettingsService} writes it.
     */
    @ColumnDefault("false")
    @Column(nullable = false)
    private Boolean fbrReportingEnabled = false;

    /** Read-only mirror of {@code store_fbr_settings.environment} (SANDBOX or PRODUCTION). */
    @ColumnDefault("'SANDBOX'")
    @Column(nullable = false, length = 50)
    private String fbrEnvironment = "SANDBOX";

    @OneToMany(mappedBy = "store")
    private Set<User> users = new HashSet<>();

    @OneToOne(fetch = FetchType.EAGER, cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "store_settings_id", nullable = false, unique = true)
    private BusinessSetting storeSettings;

    @OneToMany(mappedBy = "store")
    private Set<Product> products = new HashSet<>();

    @OneToMany(mappedBy = "store")
    private Set<Sale> sales = new HashSet<>();

    @OneToMany(mappedBy = "store")
    private Set<StockMovement> stockMovements = new HashSet<>();

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private OffsetDateTime dateCreated;

    @LastModifiedDate
    @Column(nullable = false)
    private OffsetDateTime lastUpdated;

}
