package com.sastapos.sasta_pos.tax_category;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;


public interface TaxCategoryRepository extends JpaRepository<TaxCategory, UUID> {

    TaxCategory findFirstByStoreId(UUID id);

    Optional<TaxCategory> findByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, UUID id);

    boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);

    List<TaxCategory> findAllByIsActiveTrue();

    List<TaxCategory> findAllByOrderByCodeAsc();

}
