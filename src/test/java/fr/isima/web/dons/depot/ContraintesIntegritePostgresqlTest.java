package fr.isima.web.dons.depot;

import fr.isima.web.dons.BasePostgresql;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Les contraintes de la migration V7 (clés composites, bénéficiaire, date du don, notification non lue unique), éprouvées sur un vrai PostgreSQL 17 : mêmes tests que
 * {@link ContraintesIntegriteTest} (hérités), mêmes résultats attendus, notamment pour les valeurs
 * NULL dans les unicités et les CHECK. Exige Docker : sans lui, la classe est ignorée.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(BasePostgresql.class)
@DirtiesContext
class ContraintesIntegritePostgresqlTest extends ContraintesIntegriteTest {
}
