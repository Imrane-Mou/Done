package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Avis;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.domaine.Zone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Un avis n'existe que pour un don effectué, entre ses deux parties. */
class AvisTest {

    private static final Instant MAINTENANT = Instant.parse("2026-12-19T10:00:00Z");

    private Utilisateur marie;
    private Utilisateur lucie;
    private Utilisateur paul;
    private Annonce velo;

    private static <T> T avecId(T entite, long id) {
        ReflectionTestUtils.setField(entite, "id", id);
        return entite;
    }

    @BeforeEach
    void preparer() {
        marie = avecId(new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie"), 1);
        lucie = avecId(new Utilisateur("lucie", "lucie@exemple.fr", "hash", "Lucie"), 2);
        paul = avecId(new Utilisateur("paul", "paul@exemple.fr", "hash", "Paul"), 3);
        velo = new Annonce(marie, "Vélo de ville", "Cadre acier, freins à changer", Etat.A_REPARER,
                new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, new Categorie("Divers", null, null));
        velo.changerStatut(StatutAnnonce.PUBLIEE, MAINTENANT);
    }

    private void donnerALucie() {
        velo.reserverPour(lucie, MAINTENANT);
        velo.changerStatut(StatutAnnonce.DONNEE, MAINTENANT);
    }

    @Test
    void donEffectue_chaquePartieEvalueLAutre() {
        donnerALucie();

        Avis duBeneficiaire = Avis.surDon(velo, lucie, 5, "  Très sympathique  ");
        Avis duDonneur = Avis.surDon(velo, marie, 4, " ");

        assertThat(duBeneficiaire.getDestinataire()).isEqualTo(marie);
        assertThat(duBeneficiaire.getAuteur()).isEqualTo(lucie);
        assertThat(duBeneficiaire.getAnnonce()).isEqualTo(velo);
        assertThat(duBeneficiaire.getNote()).isEqualTo(5);
        assertThat(duBeneficiaire.getCommentaire()).isEqualTo("Très sympathique");
        assertThat(duDonneur.getDestinataire()).isEqualTo(lucie);
        assertThat(duDonneur.getCommentaire()).isNull();
    }

    @Test
    void donNonEffectue_refuse() {
        assertThatThrownBy(() -> Avis.surDon(velo, lucie, 5, null))
                .as("annonce seulement publiée").isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("don effectué");

        velo.reserverPour(lucie, MAINTENANT);
        assertThat(Avis.estEvaluable(velo)).isFalse();
        assertThatThrownBy(() -> Avis.surDon(velo, lucie, 5, null))
                .as("annonce réservée, pas encore donnée").isInstanceOf(RegleMetierException.class);
    }

    /** Donnée sans bénéficiaire désigné (par exemple au sein d'un lot) : rien n'y désigne l'autre partie. */
    @Test
    void donneeSansBeneficiaire_nonEvaluable() {
        velo.changerStatut(StatutAnnonce.RESERVEE, MAINTENANT);
        velo.changerStatut(StatutAnnonce.DONNEE, MAINTENANT);

        assertThat(Avis.estEvaluable(velo)).isFalse();
        assertThatThrownBy(() -> Avis.surDon(velo, marie, 3, null)).isInstanceOf(RegleMetierException.class);
    }

    /** Le donneur ne ferme pas l'évaluation en retirant l'annonce après le don : la date du don reste. */
    @Test
    void retireeApresLeDon_resteEvaluable() {
        donnerALucie();
        velo.changerStatut(StatutAnnonce.RETIREE, MAINTENANT.plusSeconds(60));

        assertThat(velo.getDateDon()).isEqualTo(MAINTENANT);
        assertThat(Avis.estEvaluable(velo)).isTrue();
        assertThat(Avis.surDon(velo, lucie, 2, "Annonce retirée juste après").getDestinataire()).isEqualTo(marie);
    }

    /** Une réservation annulée par retrait n'est pas un don, même si le bénéficiaire reste connu. */
    @Test
    void reserveePuisRetiree_nonEvaluable() {
        velo.reserverPour(lucie, MAINTENANT);
        velo.changerStatut(StatutAnnonce.RETIREE, MAINTENANT);

        assertThat(velo.getDateDon()).isNull();
        assertThat(Avis.estEvaluable(velo)).isFalse();
        assertThatThrownBy(() -> Avis.surDon(velo, lucie, 4, null)).isInstanceOf(RegleMetierException.class);
    }

    @Test
    void tiers_refuse() {
        donnerALucie();

        assertThat(Avis.autrePartie(velo, paul.getId())).isNull();
        assertThatThrownBy(() -> Avis.surDon(velo, paul, 1, null))
                .isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("donneur et le bénéficiaire");
    }

    @Test
    void noteHorsBornes_refusee() {
        donnerALucie();

        assertThatThrownBy(() -> Avis.surDon(velo, lucie, 0, null)).isInstanceOf(RegleMetierException.class);
        assertThatThrownBy(() -> Avis.surDon(velo, lucie, 6, null)).isInstanceOf(RegleMetierException.class);
        assertThat(Avis.surDon(velo, lucie, 1, null).getNote()).isEqualTo(1);
    }

    @Test
    void autrePartie_selonLAppelant() {
        assertThat(Avis.autrePartie(velo, marie.getId())).as("sans bénéficiaire").isNull();
        donnerALucie();
        assertThat(Avis.autrePartie(velo, marie.getId())).isEqualTo(lucie);
        assertThat(Avis.autrePartie(velo, lucie.getId())).isEqualTo(marie);
        assertThat(Avis.autrePartie(velo, null)).isNull();
    }
}
