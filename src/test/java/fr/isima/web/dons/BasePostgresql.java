package fr.isima.web.dons;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Base PostgreSQL 17 (l'image de {@code docker-compose.prod.yml}) qui remplace la base
 * H2 du profil de test : conteneur démarré avec le contexte Spring, arrêté avec lui.
 * Les classes qui l'importent portent {@code @Testcontainers(disabledWithoutDocker = true)} :
 * sans Docker, elles sont ignorées (et signalées comme telles), pas en échec.
 */
@TestConfiguration(proxyBeanMethods = false)
public class BasePostgresql {

    public static final String IMAGE = "postgres:17-alpine";

    @Bean
    @ServiceConnection
    PostgreSQLContainer<?> postgresql() {
        return new PostgreSQLContainer<>(IMAGE);
    }
}
