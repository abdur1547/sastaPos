package com.sastapos.sasta_pos.fbr;

import com.sastapos.sasta_pos.store.Store;
import com.sastapos.sasta_pos.store.StoreRepository;
import com.sastapos.sasta_pos.util.NotFoundException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Production implementation of FbrCredentialVault using AES-256-GCM envelope encryption.
 * Bearer tokens are stored encrypted and never exposed outside the backend dispatch worker.
 */
@Service
@Slf4j
public class FbrAesCredentialVault implements FbrCredentialVault {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_LENGTH_BITS = 128;

    private final FbrCredentialBindingRepository bindingRepository;
    private final StoreRepository storeRepository;
    private final SecretKey masterSecretKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public FbrAesCredentialVault(
            final FbrCredentialBindingRepository bindingRepository,
            final StoreRepository storeRepository,
            @Value("${fbr.vault.master-key:sasta-pos-default-fbr-vault-master-key-2026-32}") final String masterKey) {
        this.bindingRepository = bindingRepository;
        this.storeRepository = storeRepository;
        this.masterSecretKey = deriveKey(masterKey);
    }

    @Override
    @Transactional
    public FbrCredentialBinding bindCredential(
            final UUID storeId,
            final String taxpayerIdentity,
            final String environment,
            final String plainBearerToken,
            final OffsetDateTime expiresAt) {
        final Store store = storeRepository.findById(storeId)
                .orElseThrow(() -> new NotFoundException("Store not found: " + storeId));

        final String env = (environment != null && !environment.isBlank()) ? environment.toUpperCase() : "SANDBOX";

        // Deactivate existing active binding if present and flush immediately
        bindingRepository.findByStoreIdAndTaxpayerIdentityAndEnvironmentAndActiveTrue(storeId, taxpayerIdentity, env)
                .ifPresent(existing -> {
                    existing.setActive(false);
                    existing.setUpdatedAt(OffsetDateTime.now());
                    bindingRepository.saveAndFlush(existing);
                });

        final String encrypted = encrypt(plainBearerToken);
        final FbrCredentialBinding binding = new FbrCredentialBinding();
        binding.setId(UUID.randomUUID());
        binding.setStore(store);
        binding.setTaxpayerIdentity(taxpayerIdentity);
        binding.setEnvironment(env);
        binding.setSecretReference("vault://" + UUID.randomUUID());
        binding.setEncryptedToken(encrypted);
        binding.setKeyVersion(1);
        binding.setCredentialVersion(1);
        binding.setActive(true);
        binding.setExpiresAt(expiresAt);
        binding.setCreatedAt(OffsetDateTime.now());
        binding.setUpdatedAt(OffsetDateTime.now());

        log.info("Securely bound FBR credential for store {} taxpayer {} environment {}",
                storeId, taxpayerIdentity, env);
        return bindingRepository.save(binding);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> resolveBearerToken(
            final UUID storeId,
            final String taxpayerIdentity,
            final String environment) {
        final String env = (environment != null && !environment.isBlank()) ? environment.toUpperCase() : "SANDBOX";

        Optional<FbrCredentialBinding> bindingOpt = Optional.empty();
        if (taxpayerIdentity != null && !taxpayerIdentity.isBlank()) {
            bindingOpt = bindingRepository.findByStoreIdAndTaxpayerIdentityAndEnvironmentAndActiveTrue(storeId, taxpayerIdentity, env);
        }

        if (bindingOpt.isEmpty()) {
            bindingOpt = bindingRepository.findFirstByStoreIdAndEnvironmentAndActiveTrue(storeId, env);
        }

        return bindingOpt.map(binding -> decrypt(binding.getEncryptedToken()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<FbrCredentialBinding> getActiveBinding(
            final UUID storeId,
            final String taxpayerIdentity,
            final String environment) {
        final String env = (environment != null && !environment.isBlank()) ? environment.toUpperCase() : "SANDBOX";

        if (taxpayerIdentity != null && !taxpayerIdentity.isBlank()) {
            final Optional<FbrCredentialBinding> specific = bindingRepository
                    .findByStoreIdAndTaxpayerIdentityAndEnvironmentAndActiveTrue(storeId, taxpayerIdentity, env);
            if (specific.isPresent()) {
                return specific;
            }
        }
        return bindingRepository.findFirstByStoreIdAndEnvironmentAndActiveTrue(storeId, env);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasActiveCredential(final UUID storeId, final String environment) {
        final String env = (environment != null && !environment.isBlank()) ? environment.toUpperCase() : "SANDBOX";
        return bindingRepository.findFirstByStoreIdAndEnvironmentAndActiveTrue(storeId, env).isPresent();
    }

    @Override
    @Transactional
    public void deactivateCredential(final UUID bindingId, final UUID storeId) {
        bindingRepository.findById(bindingId).ifPresent(binding -> {
            if (binding.getStore().getId().equals(storeId)) {
                binding.setActive(false);
                binding.setUpdatedAt(OffsetDateTime.now());
                bindingRepository.save(binding);
                log.info("Deactivated FBR credential binding {}", bindingId);
            }
        });
    }

    private String encrypt(final String plainText) {
        try {
            final byte[] iv = new byte[GCM_IV_LENGTH];
            secureRandom.nextBytes(iv);

            final Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, masterSecretKey, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));

            final byte[] cipherBytes = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            final ByteBuffer buffer = ByteBuffer.allocate(iv.length + cipherBytes.length);
            buffer.put(iv);
            buffer.put(cipherBytes);

            return Base64.getEncoder().encodeToString(buffer.array());
        } catch (final Exception e) {
            throw new IllegalStateException("Failed to encrypt FBR credential token", e);
        }
    }

    private String decrypt(final String cipherText) {
        try {
            final byte[] decoded = Base64.getDecoder().decode(cipherText);
            if (decoded.length < GCM_IV_LENGTH) {
                throw new IllegalArgumentException("Invalid encrypted credential format");
            }

            final byte[] iv = new byte[GCM_IV_LENGTH];
            System.arraycopy(decoded, 0, iv, 0, GCM_IV_LENGTH);

            final byte[] cipherBytes = new byte[decoded.length - GCM_IV_LENGTH];
            System.arraycopy(decoded, GCM_IV_LENGTH, cipherBytes, 0, cipherBytes.length);

            final Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, masterSecretKey, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));

            final byte[] plainBytes = cipher.doFinal(cipherBytes);
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (final Exception e) {
            throw new IllegalStateException("Failed to decrypt FBR credential token", e);
        }
    }

    private SecretKey deriveKey(final String key) {
        try {
            final MessageDigest sha = MessageDigest.getInstance("SHA-256");
            final byte[] hash = sha.digest(key.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(hash, "AES");
        } catch (final Exception e) {
            throw new IllegalStateException("Failed to derive AES key for credential vault", e);
        }
    }

}
