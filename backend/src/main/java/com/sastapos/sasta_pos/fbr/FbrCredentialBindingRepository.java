package com.sastapos.sasta_pos.fbr;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface FbrCredentialBindingRepository extends JpaRepository<FbrCredentialBinding, UUID> {

    Optional<FbrCredentialBinding> findByStoreIdAndTaxpayerIdentityAndEnvironmentAndActiveTrue(
            UUID storeId, String taxpayerIdentity, String environment);

    Optional<FbrCredentialBinding> findFirstByStoreIdAndEnvironmentAndActiveTrue(
            UUID storeId, String environment);

    List<FbrCredentialBinding> findByStoreIdAndActiveTrue(UUID storeId);

    List<FbrCredentialBinding> findByStoreId(UUID storeId);

}

