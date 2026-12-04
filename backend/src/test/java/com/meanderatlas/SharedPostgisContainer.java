package com.meanderatlas;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

public final class SharedPostgisContainer {

    private static final int SHORT_ID_LENGTH = 8;
    private static final int MAX_PREFIX_LENGTH = 54;

    private static final PostgreSQLContainer INSTANCE = createAndStart();

    private SharedPostgisContainer() {}

    public static PostgreSQLContainer instance() {
        return INSTANCE;
    }

    public static DriverManagerDataSource createIsolatedDatabase(String prefix) {
        String safePrefix = prefix.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
        if (safePrefix.length() > MAX_PREFIX_LENGTH) {
            safePrefix = safePrefix.substring(0, MAX_PREFIX_LENGTH);
        }
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, SHORT_ID_LENGTH);
        String databaseName = safePrefix + "_" + suffix;
        try (Connection connection =
                        DriverManager.getConnection(
                                INSTANCE.getJdbcUrl(),
                                INSTANCE.getUsername(),
                                INSTANCE.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE \"" + databaseName + "\"");
        } catch (SQLException ex) {
            throw new IllegalStateException(
                    "Failed to create isolated test database " + databaseName, ex);
        }
        String jdbcUrl =
                String.format(
                        Locale.ROOT,
                        "jdbc:postgresql://%s:%d/%s",
                        INSTANCE.getHost(),
                        INSTANCE.getFirstMappedPort(),
                        databaseName);
        return new DriverManagerDataSource(jdbcUrl, INSTANCE.getUsername(), INSTANCE.getPassword());
    }

    private static PostgreSQLContainer createAndStart() {
        PostgreSQLContainer container =
                new SharedContainer(
                        DockerImageName.parse(TestEnvironment.POSTGIS_IMAGE)
                                .asCompatibleSubstituteFor(
                                        TestEnvironment.POSTGRES_COMPATIBLE_IMAGE));
        container.start();
        return container;
    }

    private static final class SharedContainer extends PostgreSQLContainer {

        private SharedContainer(DockerImageName imageName) {
            super(imageName);
        }

        @Override
        public void stop() {}

        @Override
        public void close() {}
    }
}
