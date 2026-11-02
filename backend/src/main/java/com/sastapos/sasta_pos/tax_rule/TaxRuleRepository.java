package com.sastapos.sasta_pos.tax_rule;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaxRuleRepository extends JpaRepository<TaxRule, UUID> {

    Optional<TaxRule> findByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, UUID id);

    @Query("""
        SELECT r FROM TaxRule r
        WHERE r.effectiveFrom <= :date
          AND (r.effectiveTo IS NULL OR r.effectiveTo >= :date)
        ORDER BY r.code ASC
    """)
    List<TaxRule> findActiveRulesAsOf(@Param("date") LocalDate date);

    List<TaxRule> findAllByOrderByCodeAsc();

}

