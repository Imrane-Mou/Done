package fr.isima.web.dons.unitaire;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import fr.isima.web.dons.securite.LimiteurConnexions;
import fr.isima.web.dons.securite.TropDeTentativesException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Limitation des tentatives de connexion : 3 échecs par fenêtre de 10 minutes verrouillent la clé
 * (pseudo + adresse) pendant 5 minutes ; un succès remet le compteur à zéro.
 */
class LimiteurConnexionsTest {

    /** Horloge que le test fait avancer : aucun test n'attend réellement. */
    private static final class HorlogeReglable extends Clock {
        private Instant maintenant = Instant.parse("2026-12-05T10:00:00Z");

        void avancer(Duration duree) {
            maintenant = maintenant.plus(duree);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return maintenant;
        }
    }

    private static final Duration FENETRE = Duration.ofMinutes(10);
    private static final Duration BLOCAGE = Duration.ofMinutes(5);

    private HorlogeReglable horloge;
    private LimiteurConnexions limiteur;

    @BeforeEach
    void preparer() {
        horloge = new HorlogeReglable();
        limiteur = new LimiteurConnexions(3, FENETRE, BLOCAGE, 1000, horloge);
    }

    private void echecs(String cle, int nombre) {
        for (int i = 0; i < nombre; i++) {
            limiteur.echec(cle);
        }
    }

    @Test
    void sousLaLimite_aucunVerrouillage() {
        echecs("marie|1.2.3.4", 2);

        assertThatCode(() -> limiteur.verifier("marie|1.2.3.4")).doesNotThrowAnyException();
    }

    @Test
    void limiteAtteinte_cleVerrouilleePourLaDureeDeBlocage() {
        echecs("marie|1.2.3.4", 3);

        assertThatThrownBy(() -> limiteur.verifier("marie|1.2.3.4"))
                .isInstanceOfSatisfying(TropDeTentativesException.class,
                        e -> assertThat(e.delai()).isEqualTo(BLOCAGE));
    }

    @Test
    void delaiRestant_diminueAvecLeTemps() {
        echecs("marie|1.2.3.4", 3);
        horloge.avancer(Duration.ofMinutes(2));

        assertThatThrownBy(() -> limiteur.verifier("marie|1.2.3.4"))
                .isInstanceOfSatisfying(TropDeTentativesException.class,
                        e -> assertThat(e.delai()).isEqualTo(Duration.ofMinutes(3)));
    }

    @Test
    void blocageExpire_connexionAutoriseeEtCompteurRemisAZero() {
        echecs("marie|1.2.3.4", 3);
        horloge.avancer(BLOCAGE);

        assertThatCode(() -> limiteur.verifier("marie|1.2.3.4")).doesNotThrowAnyException();
        echecs("marie|1.2.3.4", 2);
        assertThatCode(() -> limiteur.verifier("marie|1.2.3.4")).doesNotThrowAnyException();
    }

    @Test
    void succes_remetLeCompteurAZero() {
        echecs("marie|1.2.3.4", 2);
        limiteur.succes("marie|1.2.3.4");
        echecs("marie|1.2.3.4", 2);

        assertThatCode(() -> limiteur.verifier("marie|1.2.3.4")).doesNotThrowAnyException();
    }

    @Test
    void echecsTropAnciens_neSAccumulentPas() {
        echecs("marie|1.2.3.4", 2);
        horloge.avancer(FENETRE);
        echecs("marie|1.2.3.4", 1);

        assertThatCode(() -> limiteur.verifier("marie|1.2.3.4")).doesNotThrowAnyException();
    }

    @Test
    void clesIndependantes_unPseudoOuUneAdresseVerrouilleNeBloquePasLesAutres() {
        echecs("marie|1.2.3.4", 3);

        assertThatCode(() -> limiteur.verifier("marie|5.6.7.8")).doesNotThrowAnyException();
        assertThatCode(() -> limiteur.verifier("paul|1.2.3.4")).doesNotThrowAnyException();
    }

    @Test
    void cle_pseudoNormalise_majusculesEtEspacesIgnores() {
        assertThat(LimiteurConnexions.cle("  Marie ", "1.2.3.4")).isEqualTo(LimiteurConnexions.cle("marie", "1.2.3.4"));
        assertThat(LimiteurConnexions.cle("marie", "1.2.3.4")).isNotEqualTo(LimiteurConnexions.cle("marie", "5.6.7.8"));
    }

    @Test
    void memoireBornee_lesCleesAnciennesSontEvincees() {
        LimiteurConnexions petit = new LimiteurConnexions(3, FENETRE, BLOCAGE, 3, horloge);

        for (int i = 0; i < 10; i++) {
            petit.echec("pseudo" + i + "|1.2.3.4");
            horloge.avancer(Duration.ofSeconds(1));
        }

        assertThat(petit.taille()).isLessThanOrEqualTo(3);
    }

    @Test
    void memoireBornee_uneCleVerrouilleeNEstEvinceeQueEnDernierRecours() {
        LimiteurConnexions petit = new LimiteurConnexions(3, FENETRE, BLOCAGE, 3, horloge);
        for (int i = 0; i < 3; i++) {
            petit.echec("victime|1.2.3.4");
        }
        horloge.avancer(Duration.ofSeconds(1));

        for (int i = 0; i < 10; i++) {
            petit.echec("balayage" + i + "|9.9.9.9");
            horloge.avancer(Duration.ofSeconds(1));
        }

        assertThatThrownBy(() -> petit.verifier("victime|1.2.3.4")).isInstanceOf(TropDeTentativesException.class);
    }
}
