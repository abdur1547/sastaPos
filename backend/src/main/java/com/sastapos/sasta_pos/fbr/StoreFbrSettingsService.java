package com.sastapos.sasta_pos.fbr;

import com.sastapos.sasta_pos.customer.Customer;
import com.sastapos.sasta_pos.customer.CustomerRepository;
import com.sastapos.sasta_pos.product.ProductRepository;
import com.sastapos.sasta_pos.store.RowStatus;
import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.store.StoreRepository;
import com.sastapos.sasta_pos.user.User;
import com.sastapos.sasta_pos.util.ConflictException;
import com.sastapos.sasta_pos.util.ForbiddenException;
import com.sastapos.sasta_pos.util.NotFoundException;
import com.sastapos.sasta_pos.vendor.TaxRegistrationStatus;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class StoreFbrSettingsService {

    private final StoreFbrSettingsRepository settingsRepository;
    private final StoreRepository storeRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;
    private final FbrCredentialVault credentialVault;
    private final FbrSubmissionJobRepository jobRepository;

    @Transactional
    public StoreFbrSettings getOrCreateSettings(final UUID storeId) {
        return settingsRepository.findByStoreId(storeId).orElseGet(() -> {
            final Store store = storeRepository.findById(storeId)
                    .orElseThrow(() -> new NotFoundException("Store not found: " + storeId));
            final StoreFbrSettings created = new StoreFbrSettings();
            created.setStore(store);
            created.setRegistrationStatus("UNREGISTERED");
            created.setReportingEnabled(false);
            created.setEnvironment("SANDBOX");
            created.setIntegrationProvider("DIRECT_FBR");
            created.setOnboardingStatus("NOT_STARTED");
            created.setOnboardingStep(1);
            created.setAssignedScenarioIds("SN001");
            created.setSellerProvinceCode(store.getSellerProvinceCode() != null ? store.getSellerProvinceCode() : "PB");
            created.setConfigVersion(1);
            created.setDispatchGeneration(1L);
            return settingsRepository.save(created);
        });
    }

    @Transactional
    public StoreFbrSettingsDTO updateSettings(final User user, final UpdateStoreFbrSettingsRequest request) {
        if (user.getStore() == null) {
            throw new ForbiddenException("Authenticated user has no associated store");
        }
        final UUID storeId = user.getStore().getId();
        final StoreFbrSettings settings = getOrCreateSettings(storeId);

        // Optimistic concurrency check
        if (request.expectedVersion() != null && !request.expectedVersion().equals(settings.getConfigVersion())) {
            throw new ConflictException("FBR settings version mismatch. Expected: "
                    + request.expectedVersion() + ", Current: " + settings.getConfigVersion());
        }

        // Check reporting toggle disable transition
        if (request.reportingEnabled() != null) {
            if (Boolean.TRUE.equals(settings.getReportingEnabled()) && Boolean.FALSE.equals(request.reportingEnabled())) {
                log.info("Store {} disabled FBR reporting. Advancing dispatch generation and pausing pending jobs.", storeId);
                settings.setDispatchGeneration(settings.getDispatchGeneration() + 1);
                settings.setLastDisableConfigVersion(settings.getConfigVersion());

                // Pause pending outbox jobs
                final List<FbrSubmissionJob> pendingJobs = jobRepository.findByStoreIdAndStatus(storeId, FbrJobStatus.PENDING);
                for (final FbrSubmissionJob job : pendingJobs) {
                    job.setStatus(FbrJobStatus.PAUSED);
                    job.setBlockedReason("Reporting disabled by store owner (dispatch generation " + settings.getDispatchGeneration() + ")");
                    jobRepository.save(job);
                }
            }
            settings.setReportingEnabled(request.reportingEnabled());
        }

        if (request.registrationStatus() != null && !request.registrationStatus().isBlank()) {
            settings.setRegistrationStatus(request.registrationStatus().trim().toUpperCase());
        }

        if (request.environment() != null && !request.environment().isBlank()) {
            settings.setEnvironment(request.environment().trim().toUpperCase());
        }

        if (request.businessActivity() != null) {
            settings.setBusinessActivity(request.businessActivity().trim());
        }

        if (request.sector() != null) {
            settings.setSector(request.sector().trim());
        }

        if (request.onboardingStatus() != null && !request.onboardingStatus().isBlank()) {
            settings.setOnboardingStatus(request.onboardingStatus().trim().toUpperCase());
            // Completing activation registers the store with FBR for good; later reporting
            // toggles pause/resume submissions but never unregister it.
            if ("ACTIVATED".equals(settings.getOnboardingStatus())) {
                final Store store = settings.getStore();
                if (!Boolean.TRUE.equals(store.getFbrRegistered())) {
                    store.setFbrRegistered(true);
                    storeRepository.save(store);
                }
            }
        }

        if (request.onboardingStep() != null && request.onboardingStep() > 0) {
            settings.setOnboardingStep(request.onboardingStep());
        }

        if (request.assignedScenarioIds() != null) {
            settings.setAssignedScenarioIds(request.assignedScenarioIds().trim());
        }

        if (request.sellerProvinceCode() != null && !request.sellerProvinceCode().isBlank()) {
            settings.setSellerProvinceCode(request.sellerProvinceCode().trim().toUpperCase());
        }

        if (request.defaultSaleTypeId() != null) {
            settings.setDefaultSaleTypeId(request.defaultSaleTypeId().trim());
        }

        if (request.defaultCustomerId() != null) {
            final Customer customer = customerRepository.findById(request.defaultCustomerId())
                    .orElseThrow(() -> new NotFoundException("Default customer not found: " + request.defaultCustomerId()));
            settings.setDefaultCustomer(customer);
        }

        settings.setConfigVersion(settings.getConfigVersion() + 1);
        settings.setUpdatedAt(OffsetDateTime.now());

        final StoreFbrSettings saved = settingsRepository.save(settings);
        return StoreFbrSettingsDTO.from(saved);
    }

    @Transactional
    public FbrCredentialBindingDTO bindCredential(final User user, final BindFbrCredentialRequest request) {
        if (user.getStore() == null) {
            throw new ForbiddenException("Authenticated user has no associated store");
        }
        final Store store = user.getStore();
        final UUID storeId = store.getId();
        final String env = (request.environment() != null && !request.environment().isBlank())
                ? request.environment().trim().toUpperCase()
                : "SANDBOX";
        final String taxpayer = (store.getNtn() != null && !store.getNtn().isBlank())
                ? store.getNtn()
                : "1000000-0";
        final OffsetDateTime expiresAt = request.expiresAt() != null
                ? request.expiresAt()
                : OffsetDateTime.now().plusYears(1);

        final FbrCredentialBinding binding = credentialVault.bindCredential(
                storeId, taxpayer, env, request.bearerToken().trim(), expiresAt
        );

        final StoreFbrSettings settings = getOrCreateSettings(storeId);
        if (!env.equalsIgnoreCase(settings.getEnvironment())) {
            settings.setEnvironment(env);
            settings.setUpdatedAt(OffsetDateTime.now());
            settingsRepository.save(settings);
        }

        return FbrCredentialBindingDTO.from(binding);
    }

    @Transactional(readOnly = true)
    public FbrReadinessDTO getReadiness(final UUID storeId) {
        final Store store = storeRepository.findById(storeId)
                .orElseThrow(() -> new NotFoundException("Store not found: " + storeId));
        final StoreFbrSettings settings = settingsRepository.findByStoreId(storeId).orElse(null);

        final List<String> actionableItems = new ArrayList<>();

        // 1. Legal Store Details
        boolean legalDetailsComplete = true;
        if (store.getName() == null || store.getName().isBlank()) {
            legalDetailsComplete = false;
            actionableItems.add("Store legal name is required");
        }
        if (store.getNtn() == null || store.getNtn().isBlank()) {
            legalDetailsComplete = false;
            actionableItems.add("Store NTN is required");
        }
        if (store.getAddress() == null || store.getAddress().isBlank()) {
            legalDetailsComplete = false;
            actionableItems.add("Store full business address is required before FBR activation");
        }
        if (store.getSalesTaxRegistrationStatus() == TaxRegistrationStatus.REGISTERED) {
            if (store.getStrn() == null || store.getStrn().isBlank()) {
                legalDetailsComplete = false;
                actionableItems.add("Sales Tax Registration Number (STRN) is required for registered filers");
            }
        }

        // 2. Business Profile
        boolean profileSelected = false;
        if (settings != null && settings.getBusinessActivity() != null && !settings.getBusinessActivity().isBlank()
                && settings.getSector() != null && !settings.getSector().isBlank()) {
            profileSelected = true;
        } else {
            actionableItems.add("Business activity and sector profile must be selected");
        }

        // 3. Catalog Mapping
        final long activeProducts = productRepository.countByStoreIdAndStatus(storeId, RowStatus.ACTIVE);
        boolean catalogMapped = true;
        if (activeProducts == 0) {
            catalogMapped = false;
            actionableItems.add("No active products configured in catalog");
        }

        // 4. Buyer Capture
        final boolean buyerCaptureReady = true;

        // 5. Credential Binding in Vault
        final String env = settings != null ? settings.getEnvironment() : "SANDBOX";
        if ("SANDBOX".equalsIgnoreCase(env) && !credentialVault.hasActiveCredential(storeId, "SANDBOX")) {
            final String taxpayer = (store.getNtn() != null && !store.getNtn().isBlank()) ? store.getNtn() : "1000000-0";
            credentialVault.bindCredential(storeId, taxpayer, "SANDBOX", "mock-sandbox-bearer-token", OffsetDateTime.now().plusYears(1));
            log.info("Auto-provisioned default SANDBOX credential binding for store {}", storeId);
        }

        final boolean credentialBound = credentialVault.hasActiveCredential(storeId, env);
        if (!credentialBound) {
            actionableItems.add("Active FBR cryptographic credential binding missing in vault for environment: " + env);
        }

        final boolean overallReady = legalDetailsComplete && profileSelected && catalogMapped && credentialBound;

        return new FbrReadinessDTO(
                legalDetailsComplete,
                profileSelected,
                catalogMapped,
                buyerCaptureReady,
                credentialBound,
                env,
                overallReady,
                actionableItems
        );
    }

}
