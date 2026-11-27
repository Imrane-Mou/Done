package fr.isima.web.dons.fonctionnel;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Vérifie que le contexte Spring démarre avec le profil de test.
 */
@SpringBootTest
@ActiveProfiles("test")
class DemarrageApplicationTest {

    @Autowired
    private ApplicationContext contexte;

    @Test
    void contexte_profilTest_demarre() {
        assertThat(contexte).isNotNull();
    }
}
