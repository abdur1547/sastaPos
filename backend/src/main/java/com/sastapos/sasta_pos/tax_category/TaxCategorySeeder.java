package com.sastapos.sasta_pos.tax_category;

import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

/**
 * Ensures the global statutory tax category catalog exists on every start.
 *
 * <p>Tax categories are reference data shared by every store. Runtime profiles build the schema
 * with Hibernate instead of Flyway, so the seed migration never runs there; without this, a fresh
 * database has no tax categories and products cannot be linked to any. The script is idempotent
 * and never overwrites existing rows.
 */
@Component
@RequiredArgsConstructor
public class TaxCategorySeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(TaxCategorySeeder.class);

    static final String SCRIPT = "db/reference/tax_categories.sql";

    private final DataSource dataSource;

    @Override
    public void run(final ApplicationArguments args) {
        final ResourceDatabasePopulator populator = new ResourceDatabasePopulator(new ClassPathResource(SCRIPT));
        populator.execute(dataSource);
        log.info("Global tax category catalog verified");
    }

}
