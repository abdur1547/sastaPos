package com.sastapos.sasta_pos.fbr;

import jakarta.validation.constraints.NotBlank;
import java.time.OffsetDateTime;

public record BindFbrCredentialRequest(
        @NotBlank(message = "Bearer token is required")
        String bearerToken,
        String environment,
        OffsetDateTime expiresAt
) {
}
