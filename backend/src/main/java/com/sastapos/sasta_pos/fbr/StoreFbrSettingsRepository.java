package com.sastapos.sasta_pos.fbr;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface StoreFbrSettingsRepository extends JpaRepository<StoreFbrSettings, UUID> {

    Optional<StoreFbrSettings> findByStoreId(UUID storeId);

}

