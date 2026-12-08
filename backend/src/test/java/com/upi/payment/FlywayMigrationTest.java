package com.upi.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;

import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/** Runs the real Flyway migrations V1..V3 and lets Hibernate VALIDATE the entities against that schema. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:flyway_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
})
class FlywayMigrationTest {
    @Autowired DataSource ds;

    @Test
    void migrationsApplyAndEntitiesValidate() {
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        Integer applied = jdbc.queryForObject("select count(*) from flyway_schema_history where success = true and \"type\" = 'SQL'", Integer.class);
        assertEquals(3, applied);
        // demo seed still present
        assertEquals(2, jdbc.queryForObject("select count(*) from accounts where vpa in ('alice@demo','bob@demo')", Integer.class));
    }
}
