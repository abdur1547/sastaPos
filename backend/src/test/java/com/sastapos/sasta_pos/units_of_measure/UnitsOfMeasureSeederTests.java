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
    void shouldRestoreMissingFbrUnits() {
        unitsOfMeasureRepository.findByCodeIgnoreCase("carat").ifPresent(unitsOfMeasureRepository::delete);
        assertThat(unitsOfMeasureRepository.findByCodeIgnoreCase("carat")).isEmpty();

        seed();

        final UnitsOfMeasure restored = unitsOfMeasureRepository.findByCodeIgnoreCase("carat").orElseThrow();
        assertThat(restored.getIsActive()).isTrue();
        assertThat(restored.getFbrUomCode()).isEqualTo("U1000053");
        assertThat(restored.getFbrUomDescription()).isEqualTo("Carat");
    }

    @Test
    void shouldRemoveUnitsThatAreNotOnFbrsList() {
        final UnitsOfMeasure box = new UnitsOfMeasure();
        box.setName("Box");
        box.setCode("box");
        box.setAllowsFraction(false);
        box.setIsActive(true);
        box.setFbrUomCode("U1000069");
        box.setFbrUomDescription("Pieces");
        unitsOfMeasureRepository.saveAndFlush(box);

        seed();

        assertThat(unitsOfMeasureRepository.findByCodeIgnoreCase("box")).isEmpty();
        assertThat(unitsOfMeasureRepository.count()).isEqualTo(29);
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
