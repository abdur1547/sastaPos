package com.sastapos.sasta_pos.units_of_measure;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;


public interface UnitsOfMeasureRepository
        extends JpaRepository<UnitsOfMeasure, UUID>, JpaSpecificationExecutor<UnitsOfMeasure> {

    Optional<UnitsOfMeasure> findByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, UUID id);

    boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);

    boolean existsByBaseUnitId(UUID baseUnitId);

}
