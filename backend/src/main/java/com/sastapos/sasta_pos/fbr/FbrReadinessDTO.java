package com.sastapos.sasta_pos.fbr;

import java.util.List;

public record FbrReadinessDTO(
        boolean legalDetailsComplete,
        boolean profileSelected,
        boolean catalogMapped,
        boolean buyerCaptureReady,
        boolean credentialBound,
        String environment,
        boolean overallReady,
        List<String> actionableItems
) {
}

