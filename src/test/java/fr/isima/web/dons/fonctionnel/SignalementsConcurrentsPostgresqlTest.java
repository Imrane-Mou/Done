package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.BasePostgresql;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Deux signalements simultanés du même auteur sur la même cible, sur un vrai PostgreSQL 17 : mêmes tests que {@link SignalementsConcurrentsTest}
 * (hérités). La seconde transaction attend sur l'index unique que la première se
 * termine, puis échoue à sa validation : la base n'en garde qu'une. Exige Docker :
 * sans lui, la classe est ignorée.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(BasePostgresql.class)
@DirtiesContext
class SignalementsConcurrentsPostgresqlTest extends SignalementsConcurrentsTest {
}
