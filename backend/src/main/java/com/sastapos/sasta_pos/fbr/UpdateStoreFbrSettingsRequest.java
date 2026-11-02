package com.sastapos.sasta_pos.fbr;

import java.util.UUID;

public record UpdateStoreFbrSettingsRequest(
        Integer expectedVersion,
        Boolean reportingEnabled,
        String registrationStatus,
        String environment,
        String businessActivity,
        String sector,
        String onboardingStatus,
        Integer onboardingStep,
        String assignedScenarioIds,
        String sellerProvinceCode,
        String defaultSaleTypeId,
        UUID defaultCustomerId
) {
}

