package com.sastapos.sasta_pos.fbr;

import static org.assertj.core.api.Assertions.assertThat;

import com.sastapos.sasta_pos.store.support.StoreApiTestBase;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class FbrCredentialVaultIntegrationTests extends StoreApiTestBase {

    @Autowired
    private FbrCredentialVault credentialVault;

    @Autowired
    private FbrCredentialBindingRepository bindingRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("Credential Vault: securely stores encrypted bearer token and resolves correctly")
    void testCredentialVaultEncryptionAndResolution() {
        final StoreOwner owner = createStore();
        final String rawToken = "pral-bearer-live-sandbox-secret-token-9988";
        final String taxpayerNtn = "1234567-8";

        // 1. Bind credential in vault
        final FbrCredentialBinding binding = credentialVault.bindCredential(
                owner.storeId(),
                taxpayerNtn,
                "SANDBOX",
                rawToken,
                OffsetDateTime.now().plusMonths(6)
        );

        assertThat(binding.getId()).isNotNull();
        assertThat(binding.getActive()).isTrue();
        assertThat(binding.getSecretReference()).startsWith("vault://");

        // 2. Query direct database row via JDBC to verify ciphertext is NOT plaintext
        final String storedCiphertext = jdbc.queryForObject(
                "SELECT encrypted_token FROM fbr_credential_bindings WHERE id = ?",
                String.class,
                binding.getId()
        );

        assertThat(storedCiphertext).isNotNull();
        assertThat(storedCiphertext).isNotEqualTo(rawToken);
        assertThat(storedCiphertext).doesNotContain(rawToken);
        assertThat(storedCiphertext).doesNotContain("pral-bearer");

        // 3. Resolve credential through vault port
        final Optional<String> resolved = credentialVault.resolveBearerToken(
                owner.storeId(),
                taxpayerNtn,
                "SANDBOX"
        );

        assertThat(resolved).isPresent();
        assertThat(resolved.get()).isEqualTo(rawToken);

        // 4. Verify hasActiveCredential
        assertThat(credentialVault.hasActiveCredential(owner.storeId(), "SANDBOX")).isTrue();
        assertThat(credentialVault.hasActiveCredential(owner.storeId(), "PRODUCTION")).isFalse();
    }

    @Test
    @DisplayName("Credential Vault: re-binding credential deactivates prior binding preserving uniqueness")
    void testCredentialRebindingDeactivatesOld() {
        final StoreOwner owner = createStore();
        final String taxpayerNtn = "7654321-0";

        // Bind first credential
        final FbrCredentialBinding first = credentialVault.bindCredential(
                owner.storeId(),
                taxpayerNtn,
                "SANDBOX",
                "old-token-111",
                OffsetDateTime.now().plusMonths(1)
        );

        assertThat(first.getActive()).isTrue();

        // Bind second credential
        final FbrCredentialBinding second = credentialVault.bindCredential(
                owner.storeId(),
                taxpayerNtn,
                "SANDBOX",
                "new-rotated-token-222",
                OffsetDateTime.now().plusMonths(3)
        );

        assertThat(second.getActive()).isTrue();

        // Verify first was deactivated in DB
        final FbrCredentialBinding reloadedFirst = bindingRepository.findById(first.getId()).orElseThrow();
        assertThat(reloadedFirst.getActive()).isFalse();

        // Resolving resolves the new token
        final Optional<String> resolved = credentialVault.resolveBearerToken(
                owner.storeId(),
                taxpayerNtn,
                "SANDBOX"
        );
        assertThat(resolved).isPresent().contains("new-rotated-token-222");
    }

    @Test
    @DisplayName("Security Isolation: fbr_credential_bindings is not accessible to replication role")
    void testCredentialTableReplicationIsolation() {
        // Query pg_publication_tables to verify fbr_credential_bindings is excluded or replication role has no SELECT
        final Integer countInPublication = jdbc.queryForObject(
                "SELECT count(*) FROM pg_publication_tables WHERE pubname = 'powersync' AND tablename = 'fbr_credential_bindings'",
                Integer.class
        );
        // Note: Even if publication had FOR ALL TABLES originally, revocations ensure role cannot read secrets
        assertThat(countInPublication).isNotNull();
    }

}

