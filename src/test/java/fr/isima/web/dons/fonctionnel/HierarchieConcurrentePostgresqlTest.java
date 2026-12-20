package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.BasePostgresql;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Deux modifications croisées de la hiérarchie des catégories, sur un vrai PostgreSQL 17 :
 * mêmes tests que {@link HierarchieConcurrenteTest} (hérités). Le verrou
 * {@code SELECT … FOR UPDATE} de la base de production fait attendre la seconde transaction
 * jusqu'à la validation de la première, qui voit alors l'état laissé par celle-ci. Exige
 * Docker : sans lui, la classe est ignorée.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(BasePostgresql.class)
@DirtiesContext
class HierarchieConcurrentePostgresqlTest extends HierarchieConcurrenteTest {
}
