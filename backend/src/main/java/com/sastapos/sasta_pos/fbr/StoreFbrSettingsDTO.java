package com.sastapos.sasta_pos.fbr;

import java.time.OffsetDateTime;
import java.util.UUID;

public record StoreFbrSettingsDTO(
        UUID id,
        UUID storeId,
        String registrationStatus,
        Boolean reportingEnabled,
        String environment,
        String integrationProvider,
        String businessActivity,
        String sector,
        String onboardingStatus,
        Integer onboardingStep,
        String assignedScenarioIds,
        String sellerProvinceCode,
        String defaultSaleTypeId,
        UUID defaultCustomerId,
        Integer configVersion,
        Long dispatchGeneration,
        Integer lastDisableConfigVersion,
        String readinessChecksJson,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    public static StoreFbrSettingsDTO from(final StoreFbrSettings entity) {
        return new StoreFbrSettingsDTO(
                entity.getId(),
                entity.getStore().getId(),
                entity.getRegistrationStatus(),
                entity.getReportingEnabled(),
                entity.getEnvironment(),
                entity.getIntegrationProvider(),
                entity.getBusinessActivity(),
                entity.getSector(),
                entity.getOnboardingStatus(),
                entity.getOnboardingStep(),
                entity.getAssignedScenarioIds(),
                entity.getSellerProvinceCode(),
                entity.getDefaultSaleTypeId(),
                entity.getDefaultCustomer() != null ? entity.getDefaultCustomer().getId() : null,
                entity.getConfigVersion(),
                entity.getDispatchGeneration(),
                entity.getLastDisableConfigVersion(),
                entity.getReadinessChecksJson(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}

