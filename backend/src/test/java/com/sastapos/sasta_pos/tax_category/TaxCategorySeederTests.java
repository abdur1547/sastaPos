package com.sastapos.sasta_pos.tax_category;

import static org.assertj.core.api.Assertions.assertThat;

import com.sastapos.sasta_pos.store.support.StoreApiTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;

/**
 * Tax categories are global reference data, seeded on start-up independently of Flyway
 * so databases built by Hibernate (ddl-auto) are never left without tax categories.
 */
class TaxCategorySeederTests extends StoreApiTestBase {

    @Autowired
    private TaxCategorySeeder seeder;

    @Test
    void shouldRestoreMissingGlobalTaxCategory() {
        taxCategoryRepository.findByCodeIgnoreCase("FURTHER4").ifPresent(taxCategoryRepository::delete);
        assertThat(taxCategoryRepository.findByCodeIgnoreCase("FURTHER4")).isEmpty();

        seed();

        final TaxCategory restored = taxCategoryRepository.findByCodeIgnoreCase("FURTHER4").orElseThrow();
        assertThat(restored.getIsActive()).isTrue();
        assertThat(restored.getRate()).isEqualTo(4.0);
        assertThat(restored.getTaxType()).isEqualTo("FURTHER_TAX");
    }

    @Test
    void shouldBeIdempotentAndPreserveExistingRows() {
        final TaxCategory gst = taxCategoryRepository.findByCodeIgnoreCase("GST18").orElseThrow();
        final Double originalRate = gst.getRate();
        gst.setRate(17.0);
        taxCategoryRepository.save(gst);
        final long before = taxCategoryRepository.count();

        try {
            seed();
            seed();

            assertThat(taxCategoryRepository.count()).isEqualTo(before);
            assertThat(taxCategoryRepository.findByCodeIgnoreCase("GST18").orElseThrow().getRate())
                    .isEqualTo(17.0);
        } finally {
            final TaxCategory restore = taxCategoryRepository.findByCodeIgnoreCase("GST18").orElseThrow();
            restore.setRate(originalRate);
            taxCategoryRepository.save(restore);
        }
    }

    private void seed() {
        seeder.run(new DefaultApplicationArguments());
    }

}
