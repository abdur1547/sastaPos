package com.sastapos.sasta_pos.fbr;

import java.time.OffsetDateTime;
import java.util.UUID;

public record FbrCredentialBindingDTO(
        UUID id,
        UUID storeId,
        String taxpayerIdentity,
        String environment,
        boolean active,
        OffsetDateTime expiresAt,
        OffsetDateTime createdAt
) {
    public static FbrCredentialBindingDTO from(final FbrCredentialBinding binding) {
        return new FbrCredentialBindingDTO(
                binding.getId(),
                binding.getStore().getId(),
                binding.getTaxpayerIdentity(),
                binding.getEnvironment(),
                Boolean.TRUE.equals(binding.getActive()),
                binding.getExpiresAt(),
                binding.getCreatedAt()
        );
    }
}
