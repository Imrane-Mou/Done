package fr.isima.web.dons.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Audit JPA : {@code @CreatedDate} / {@code @LastModifiedDate} renseignés
 * automatiquement, en {@link Instant} UTC, à partir d'une horloge injectable
 * (remplaçable dans les tests).
 */
@Configuration(proxyBeanMethods = false)
@EnableJpaAuditing(dateTimeProviderRef = "fournisseurDateAudit")
public class ConfigurationJpa {

    @Bean
    Clock horloge() {
        return Clock.systemUTC();
    }

    @Bean
    DateTimeProvider fournisseurDateAudit(Clock horloge) {
        return () -> Optional.of(Instant.now(horloge));
    }
}
