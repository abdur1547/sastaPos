package com.sastapos.sasta_pos.fbr;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Backend-only credential store port for resolving and managing FBR taxpayer credentials.
 */
public interface FbrCredentialVault {

    FbrCredentialBinding bindCredential(UUID storeId, String taxpayerIdentity, String environment, String plainBearerToken, OffsetDateTime expiresAt);

    Optional<String> resolveBearerToken(UUID storeId, String taxpayerIdentity, String environment);

    Optional<FbrCredentialBinding> getActiveBinding(UUID storeId, String taxpayerIdentity, String environment);

    boolean hasActiveCredential(UUID storeId, String environment);

    void deactivateCredential(UUID bindingId, UUID storeId);

}

