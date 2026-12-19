package fr.isima.web.dons.unitaire;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.TransitionInterditeException;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.domaine.Zone;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Réserver une annonce pour quelqu'un : bénéficiaire, cycle de vie et cas interdits. */
class ReservationAnnonceTest {

    private static final Instant T0 = Instant.parse("2026-12-05T10:00:00Z");

    private Utilisateur marie;
    private Utilisateur paul;
    private Annonce annonce;

    @BeforeEach
    void preparer() {
        marie = new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie");
        paul = new Utilisateur("paul", "paul@exemple.fr", "hash", "Paul");
        annonce = new Annonce(marie, "Vélo de ville", "Cadre acier, freins à changer", Etat.A_REPARER,
                new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, new Categorie("Divers", null, null));
        annonce.changerStatut(StatutAnnonce.PUBLIEE, T0);
    }

    @Test
    void reserverPour_annoncePubliee_devientReserveeAuNomDuBeneficiaire() {
        annonce.reserverPour(paul, T0);

        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.RESERVEE);
        assertThat(annonce.getReservataire()).isSameAs(paul);
    }

    @Test
    void reserverPour_ledonneurLuiMeme_refuse() {
        assertThatThrownBy(() -> annonce.reserverPour(marie, T0)).isInstanceOf(RegleMetierException.class);
        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.PUBLIEE);
    }

    @Test
    void reserverPour_brouillon_transitionInterdite() {
        Annonce brouillon = new Annonce(marie, "Table basse", "Plateau en chêne massif", Etat.BON_ETAT,
                new Zone("63000", "Clermont-Ferrand"), ModeRemise.ENVOI, new Categorie("Divers", null, null));

        assertThatThrownBy(() -> brouillon.reserverPour(paul, T0)).isInstanceOf(TransitionInterditeException.class);
        assertThat(brouillon.getReservataire()).isNull();
    }

    @Test
    void reserverPour_dejaReservee_refuse() {
        annonce.reserverPour(paul, T0);
        Utilisateur lucie = new Utilisateur("lucie", "lucie@exemple.fr", "hash", "Lucie");

        assertThatThrownBy(() -> annonce.reserverPour(lucie, T0)).isInstanceOf(RegleMetierException.class);
        assertThat(annonce.getReservataire()).isSameAs(paul);
    }

    @Test
    void retourALaPublication_effaceLeBeneficiaire() {
        annonce.reserverPour(paul, T0);

        annonce.changerStatut(StatutAnnonce.PUBLIEE, T0);

        assertThat(annonce.getReservataire()).isNull();
    }

    @Test
    void donnee_conserveLeBeneficiaire() {
        annonce.reserverPour(paul, T0);

        annonce.changerStatut(StatutAnnonce.DONNEE, T0);

        assertThat(annonce.getReservataire()).isSameAs(paul);
    }

    @Test
    void reservationSansBeneficiaire_resteAutorisee() {
        annonce.changerStatut(StatutAnnonce.RESERVEE, T0);

        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.RESERVEE);
        assertThat(annonce.getReservataire()).isNull();
    }
}
