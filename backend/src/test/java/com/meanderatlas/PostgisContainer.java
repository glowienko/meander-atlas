package com.meanderatlas;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@Tag("e2e")
public interface PostgisContainer {

    @ServiceConnection PostgreSQLContainer POSTGIS = startPostgis();

    static DataSource schemaDataSource(String schema) {
        String baseUrl = POSTGIS.getJdbcUrl();
        String separator = baseUrl.contains("?") ? "&" : "?";
        return new DriverManagerDataSource(
                baseUrl + separator + "currentSchema=" + schema + ",public",
                POSTGIS.getUsername(),
                POSTGIS.getPassword());
    }

    static void migrateSchema(DataSource dataSource, String schema, String target) {
        Flyway.configure()
                .dataSource(dataSource)
                .defaultSchema(schema)
                .schemas(schema, "public")
                .createSchemas(true)
                .target(target)
                .load()
                .migrate();
    }

    private static PostgreSQLContainer startPostgis() {
        PostgreSQLContainer container =
                new PostgreSQLContainer(
                                DockerImageName.parse(TestEnvironment.POSTGIS_IMAGE)
                                        .asCompatibleSubstituteFor("postgres"))
                        .withInitScript("postgis-test-init.sql");
        container.start();
        return container;
    }
}
