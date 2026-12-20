package fr.isima.web.dons.depot;

import fr.isima.web.dons.BasePostgresql;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.sql.DataSource;
import java.util.UUID;

/**
 * La reprise de données de V7 ({@link MigrationV7Test}, hérité) sur un vrai PostgreSQL 17 :
 * mises à jour corrélées, contraintes ajoutées sur des tables déjà remplies. Une base
 * neuve par test, dans un même conteneur. Exige Docker : sans lui, la classe est ignorée.
 */
@Testcontainers(disabledWithoutDocker = true)
class MigrationV7PostgresqlTest extends MigrationV7Test {

    @Container
    private static final PostgreSQLContainer<?> POSTGRESQL = new PostgreSQLContainer<>(BasePostgresql.IMAGE);

    @Override
    DataSource nouvelleBase() {
        String base = "migration_v7_" + UUID.randomUUID().toString().replace("-", "");
        new JdbcTemplate(source(POSTGRESQL.getDatabaseName())).execute("create database " + base);
        return source(base);
    }

    private static DataSource source(String base) {
        return new DriverManagerDataSource("jdbc:postgresql://" + POSTGRESQL.getHost() + ":"
                + POSTGRESQL.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT) + "/" + base,
                POSTGRESQL.getUsername(), POSTGRESQL.getPassword());
    }
}
