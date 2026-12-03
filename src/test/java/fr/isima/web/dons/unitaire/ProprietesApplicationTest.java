package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.config.ProprietesApplication;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La clé de signature de développement est refusée en production. */
class ProprietesApplicationTest {

    private static void verifier(String profil, String cle) {
        ProprietesApplication proprietes = new ProprietesApplication();
        proprietes.getSecurite().setCleSecrete(cle);
        MockEnvironment environnement = new MockEnvironment();
        environnement.setActiveProfiles(profil);
        proprietes.setEnvironment(environnement);
        ReflectionTestUtils.invokeMethod(proprietes, "verifier");
    }

    @Test
    void production_cleDeDeveloppement_demarrageRefuse() {
        assertThatThrownBy(() -> verifier("prod", ProprietesApplication.CLE_DE_DEVELOPPEMENT))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CLE_SECRETE");
    }

    @Test
    void production_cleFournie_accepte() {
        assertThatCode(() -> verifier("prod", "une-cle-de-production-tiree-au-hasard-0123456789"))
                .doesNotThrowAnyException();
    }

    @Test
    void developpement_cleDeDeveloppement_acceptee() {
        assertThatCode(() -> verifier("dev", ProprietesApplication.CLE_DE_DEVELOPPEMENT)).doesNotThrowAnyException();
    }
}
