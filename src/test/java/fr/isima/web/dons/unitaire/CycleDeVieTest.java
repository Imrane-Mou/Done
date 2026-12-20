package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.MotCle;
import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.StatutLot;
import fr.isima.web.dons.domaine.TransitionInterditeException;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.domaine.Zone;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.stream.IntStream;

import static fr.isima.web.dons.domaine.StatutAnnonce.BROUILLON;
import static fr.isima.web.dons.domaine.StatutAnnonce.DONNEE;
import static fr.isima.web.dons.domaine.StatutAnnonce.PUBLIEE;
import static fr.isima.web.dons.domaine.StatutAnnonce.RESERVEE;
import static fr.isima.web.dons.domaine.StatutAnnonce.RETIREE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Cycle de vie des annonces et des lots (règles du domaine, sans Spring). */
class CycleDeVieTest {

    private static final Instant T0 = Instant.parse("2026-11-20T09:00:00Z");

    @ParameterizedTest(name = "{0} → {1} : {2}")
    @CsvSource({
            "BROUILLON, PUBLIEE,   true",
            "BROUILLON, RETIREE,   true",
            "BROUILLON, RESERVEE,  false",
            "BROUILLON, DONNEE,    false",
            "PUBLIEE,   RESERVEE,  true",
            "PUBLIEE,   RETIREE,   true",
            "PUBLIEE,   DONNEE,    false",
            "PUBLIEE,   BROUILLON, false",
            "RESERVEE,  DONNEE,    true",
            "RESERVEE,  PUBLIEE,   true",
            "RESERVEE,  RETIREE,   true",
            "RESERVEE,  BROUILLON, false",
            "DONNEE,    RETIREE,   true",
            "DONNEE,    PUBLIEE,   false",
            "RETIREE,   PUBLIEE,   false",
            "RETIREE,   RETIREE,   false"
    })
    void peutPasserA_matriceDesTransitions(StatutAnnonce depuis, StatutAnnonce vers, boolean autorise) {
        assertThat(depuis.peutPasserA(vers)).isEqualTo(autorise);
    }

    @ParameterizedTest(name = "{0} → {1} : {2}")
    @CsvSource({
            "OUVERT,  RESERVE, true",
            "OUVERT,  DONNE,   false",
            "RESERVE, DONNE,   true",
            "RESERVE, OUVERT,  true",
            "DONNE,   OUVERT,  false",
            "DONNE,   RETIRE,  true",
            "RETIRE,  OUVERT,  false"
    })
    void statutLot_peutPasserA_matriceDesTransitions(StatutLot depuis, StatutLot vers, boolean autorise) {
        assertThat(depuis.peutPasserA(vers)).isEqualTo(autorise);
    }

    @Test
    void changerStatut_premierePublication_dateEtSignal() {
        Annonce annonce = nouvelleAnnonce();

        boolean premiere = annonce.changerStatut(PUBLIEE, T0);

        assertThat(premiere).isTrue();
        assertThat(annonce.getStatut()).isEqualTo(PUBLIEE);
        assertThat(annonce.getDatePublication()).isEqualTo(T0);
    }

    @Test
    void changerStatut_republicationApresReservation_pasDeNouvelleNotification() {
        Annonce annonce = nouvelleAnnonce();
        annonce.changerStatut(PUBLIEE, T0);
        annonce.changerStatut(RESERVEE, T0.plusSeconds(60));

        boolean premiere = annonce.changerStatut(PUBLIEE, T0.plusSeconds(120));

        assertThat(premiere).isFalse();
        assertThat(annonce.getDatePublication()).isEqualTo(T0);
    }

    @Test
    void changerStatut_memeStatut_sansEffet() {
        Annonce annonce = nouvelleAnnonce();
        assertThat(annonce.changerStatut(BROUILLON, T0)).isFalse();
        assertThat(annonce.getStatut()).isEqualTo(BROUILLON);
    }

    @Test
    void changerStatut_transitionInterdite_exception() {
        Annonce annonce = nouvelleAnnonce();
        assertThatThrownBy(() -> annonce.changerStatut(DONNEE, T0))
                .isInstanceOf(TransitionInterditeException.class)
                .hasMessageContaining("BROUILLON")
                .hasMessageContaining("DONNEE");
    }

    @Test
    void retirer_depuisNimporteQuelStatutActif_autorise() {
        Annonce annonce = nouvelleAnnonce();
        annonce.changerStatut(PUBLIEE, T0);
        annonce.changerStatut(RETIREE, T0);
        assertThat(annonce.getStatut()).isEqualTo(RETIREE);
    }

    @Test
    void motsCles_auPlusDix() {
        Annonce annonce = nouvelleAnnonce();
        IntStream.range(0, Annonce.MAX_MOTS_CLES).forEach(i -> annonce.ajouterMotCle(new MotCle("mot" + i)));

        assertThat(annonce.getMotsCles()).hasSize(Annonce.MAX_MOTS_CLES);
        assertThatThrownBy(() -> annonce.ajouterMotCle(new MotCle("de-trop")))
                .isInstanceOf(RegleMetierException.class);
    }

    @Test
    void motsCles_ajoutIdempotentEtRetraitParLibelleBrut() {
        Annonce annonce = nouvelleAnnonce();
        annonce.ajouterMotCle(new MotCle("vélo"));
        annonce.ajouterMotCle(new MotCle("VELO"));
        assertThat(annonce.getMotsCles()).extracting(MotCle::getLibelle).containsExactly("velo");

        annonce.retirerMotCle("Vélo");
        assertThat(annonce.getMotsCles()).isEmpty();
    }

    private static Annonce nouvelleAnnonce() {
        Utilisateur donneur = new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie");
        return new Annonce(donneur, "Vélo de ville", "Cadre acier, freins à changer",
                Etat.A_REPARER, new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, new Categorie("Divers", null, null));
    }
}
