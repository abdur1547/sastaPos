package com.sastapos.sasta_pos.units_of_measure;

import static org.assertj.core.api.Assertions.assertThat;

import com.sastapos.sasta_pos.store.support.StoreApiTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;

/**
 * Units of measure are global reference data, seeded on start-up independently of Flyway
 * so databases built by Hibernate (ddl-auto) are never left without units.
 */
class UnitsOfMeasureSeederTests extends StoreApiTestBase {

    @Autowired
    private UnitsOfMeasureSeeder seeder;

    @Test
    void shouldRestoreMissingGlobalUnitsAndWirePackagingToBaseUnit() {
        unitsOfMeasureRepository.findByCodeIgnoreCase("box-6").ifPresent(unitsOfMeasureRepository::delete);
        assertThat(unitsOfMeasureRepository.findByCodeIgnoreCase("box-6")).isEmpty();

        seed();

        final UnitsOfMeasure restored = unitsOfMeasureRepository.findByCodeIgnoreCase("box-6").orElseThrow();
        assertThat(restored.getIsActive()).isTrue();
        assertThat(restored.getIsFbrStandard()).isFalse();
        final UnitsOfMeasure pack = unitsOfMeasureRepository.findByCodeIgnoreCase("pack").orElseThrow();
        assertThat(restored.getBaseUnit()).isNotNull();
        assertThat(restored.getBaseUnit().getId()).isEqualTo(pack.getId());
    }

    @Test
    void shouldBeIdempotentAndPreserveExistingRows() {
        final UnitsOfMeasure kg = unitsOfMeasureRepository.findByCodeIgnoreCase("kg").orElseThrow();
        final String originalName = kg.getName();
        kg.setName("Kilogram (store default)");
        unitsOfMeasureRepository.save(kg);
        final long before = unitsOfMeasureRepository.count();

        try {
            seed();
            seed();

            assertThat(unitsOfMeasureRepository.count()).isEqualTo(before);
            assertThat(unitsOfMeasureRepository.findByCodeIgnoreCase("kg").orElseThrow().getName())
                    .isEqualTo("Kilogram (store default)");
        } finally {
            final UnitsOfMeasure restore = unitsOfMeasureRepository.findByCodeIgnoreCase("kg").orElseThrow();
            restore.setName(originalName);
            unitsOfMeasureRepository.save(restore);
        }
    }

    private void seed() {
        seeder.run(new DefaultApplicationArguments());
    }

}
