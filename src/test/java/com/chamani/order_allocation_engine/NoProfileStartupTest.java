package com.chamani.order_allocation_engine;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The application must start with NO profile on a database that the dev or demo profile has already used.
 *
 * Those profiles add db/seed (a repeatable migration, "dev seed warehouses") to the Flyway locations, so Flyway records it
 * in flyway_schema_history. An app started without them does not have that location, and Flyway's validation used to refuse
 * the database: "Detected applied migration not resolved locally: dev seed warehouses". This happens in practice: the
 * Docker stack runs with the demo profile and fills the local database, and the app run from the IDE has no profile.
 *
 * It has its own database, so the seed rows never reach the one the other tests share, and it starts the real application
 * (not a slice) the way `java -jar` does.
 */
class NoProfileStartupTest {

    private static final PostgreSQLContainer<?> SERVER = new PostgreSQLContainer<>("postgres:18");

    @BeforeAll
    static void startServer() {
        SERVER.start();
    }

    @AfterAll
    static void stopServer() {
        SERVER.stop();
    }

    private static String urlOf(String database) {
        return "jdbc:postgresql://" + SERVER.getHost() + ":" + SERVER.getMappedPort(5432) + "/" + database;
    }

    private static JdbcTemplate jdbc(String database) {
        return new JdbcTemplate(new DriverManagerDataSource(urlOf(database), SERVER.getUsername(), SERVER.getPassword()));
    }

    /** A new, empty database where the migrations AND the seed have been applied, as the dev or demo profile does. */
    private static String seededDatabase(String name) {
        jdbc(SERVER.getDatabaseName()).execute("CREATE DATABASE " + name);
        Flyway.configure()
                .dataSource(urlOf(name), SERVER.getUsername(), SERVER.getPassword())
                .locations("classpath:db/migration", "classpath:db/seed")      // the locations of the dev and demo profiles
                .load()
                .migrate();
        return name;
    }

    /**
     * The real application, started like `java -jar` with no profile, against the given database. The datasource is given as
     * command-line arguments, which beat application.properties: SpringApplicationBuilder.properties() would not, and the
     * application would quietly connect to the developer's own database at localhost:5433.
     */
    private static ConfigurableApplicationContext startWithNoProfile(String database) {
        return new SpringApplicationBuilder(OrderAllocationEngineApplication.class)
                .run("--spring.datasource.url=" + urlOf(database),
                        "--spring.datasource.username=" + SERVER.getUsername(),
                        "--spring.datasource.password=" + SERVER.getPassword(),
                        "--spring.docker.compose.enabled=false",
                        "--server.port=0");
    }

    @Test
    void startsWithNoProfile_onADatabaseThatAlreadyHasTheSeedMigration() {
        String database = seededDatabase("seeded");
        assertThat(jdbc(database).queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE description = 'dev seed warehouses' AND success", Integer.class))
                .as("the database really has the seed migration recorded").isEqualTo(1);

        try (ConfigurableApplicationContext context = startWithNoProfile(database)) {
            assertThat(context.getEnvironment().getActiveProfiles()).as("no profile").isEmpty();
            assertThat(context.getEnvironment().getProperty("spring.flyway.locations"))
                    .as("the default Flyway locations do not include the seed").isEqualTo("classpath:db/migration");
            assertThat(context.isRunning()).isTrue();
            assertThat(context.getEnvironment().getProperty("spring.datasource.url"))
                    .as("the test database, not the developer's own").isEqualTo(urlOf(database));

            // and the seed rows are still there, untouched
            JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM warehouse", Integer.class)).isEqualTo(3);
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM flyway_schema_history WHERE description = 'dev seed warehouses'", Integer.class)).isEqualTo(1);
        }
    }

    /** The fix is only for the optional seed: a schema migration that went missing must still stop the application. */
    @Test
    void aMissingSchemaMigration_isStillRefused() {
        String database = seededDatabase("ghosted");
        // an applied versioned migration (3.5, between the real 3 and 4) that this version of the code does not have
        jdbc(database).update("""
                INSERT INTO flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, execution_time, success)
                SELECT max(installed_rank) + 1, '3.5', 'ghost schema change', 'SQL', 'V3_5__ghost_schema_change.sql', 1, 'test', 1, true
                  FROM flyway_schema_history
                """);

        assertThatThrownBy(() -> startWithNoProfile(database).close())
                .hasStackTraceContaining("Detected applied migration not resolved locally: 3.5.");   // only the schema one, not the seed
    }
}
