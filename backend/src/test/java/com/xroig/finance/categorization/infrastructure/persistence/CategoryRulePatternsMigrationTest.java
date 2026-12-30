package com.xroig.finance.categorization.infrastructure.persistence;

import com.xroig.finance.PostgresTestBase;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Data-migration test for {@code V9}: takes a scratch database to {@code V8}, inserts rules
 * in the old {@code a|b|c} format and checks that V9 splits them without losing words.
 */
class CategoryRulePatternsMigrationTest extends PostgresTestBase {

    private static final String DATABASE = "migracion_v9";

    @Test
    void v9_splitsPatternsIntoRows() {
        new JdbcTemplate(dataSource(POSTGRES.getDatabaseName())).execute("create database " + DATABASE);
        DriverManagerDataSource dataSource = dataSource(DATABASE);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        flyway(dataSource, "8").migrate();
        jdbc.update("insert into categories (id, name, type, color) overriding system value "
                + "values (900, 'Super', 'EXPENSE', '#000000')");
        rule(jdbc, 1, "consum|lidl|spar");
        rule(jdbc, 2, " Nómina || lidl |NOMINA|LIDL|");
        rule(jdbc, 3, "|");
        rule(jdbc, 4, "x".repeat(255));

        flyway(dataSource, "9").migrate();

        assertThat(patterns(jdbc, 1)).containsExactly("consum", "lidl", "spar");
        assertThat(patterns(jdbc, 2)).containsExactly("Nómina", "lidl");
        assertThat(patterns(jdbc, 4)).containsExactly("x".repeat(255));
        assertThat(jdbc.queryForList("select position from category_rule_patterns where rule_id = 2 "
                + "order by position", Integer.class)).containsExactly(0, 1);
        // Una regla sin ninguna palabra nunca coincidía con nada: se elimina.
        assertThat(jdbc.queryForList("select id from category_rules order by id", Long.class))
                .containsExactly(1L, 2L, 4L);
    }

    private static DriverManagerDataSource dataSource(String database) {
        String url = "jdbc:postgresql://%s:%d/%s".formatted(POSTGRES.getHost(),
                POSTGRES.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT), database);
        return new DriverManagerDataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private static Flyway flyway(DriverManagerDataSource dataSource, String target) {
        return Flyway.configure().dataSource(dataSource).target(target).load();
    }

    private static void rule(JdbcTemplate jdbc, long id, String pattern) {
        jdbc.update("insert into category_rules (id, pattern, category_id) overriding system value "
                + "values (?, ?, 900)", id, pattern);
    }

    private static List<String> patterns(JdbcTemplate jdbc, long ruleId) {
        return jdbc.queryForList("select pattern from category_rule_patterns where rule_id = ? "
                + "order by position", String.class, ruleId);
    }
}
