package com.sastapos.sasta_pos.units_of_measure;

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
 * Ensures the global units-of-measure catalog exists on every start.
 *
 * <p>Units of measure are reference data shared by every store (there is no store scope).
 * Runtime profiles build the schema with Hibernate instead of Flyway, so the seed migrations
 * never run there; without this, a fresh database has no units and products cannot be created.
 * The script is idempotent and never overwrites existing rows.
 */
@Component
@RequiredArgsConstructor
public class UnitsOfMeasureSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(UnitsOfMeasureSeeder.class);

    static final String SCRIPT = "db/reference/units_of_measure.sql";

    private final DataSource dataSource;

    @Override
    public void run(final ApplicationArguments args) {
        final ResourceDatabasePopulator populator = new ResourceDatabasePopulator(new ClassPathResource(SCRIPT));
        populator.execute(dataSource);
        log.info("Global units of measure catalog verified");
    }

}
