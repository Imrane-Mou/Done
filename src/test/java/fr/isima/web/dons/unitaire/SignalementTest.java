package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.MotifSignalement;
import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.Signalement;
import fr.isima.web.dons.domaine.StatutSignalement;
import fr.isima.web.dons.domaine.TransitionInterditeException;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.domaine.Zone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Création d'un signalement (cible, auto-signalement, motif) et transitions de statut. */
class SignalementTest {

    private static final Instant MAINTENANT = Instant.parse("2026-12-19T10:00:00Z");

    private Utilisateur marie;
    private Utilisateur lucie;
    private Utilisateur admin;
    private Annonce velo;

    private static <T> T avecId(T entite, long id) {
        ReflectionTestUtils.setField(entite, "id", id);
        return entite;
    }

    @BeforeEach
    void preparer() {
        marie = avecId(new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie"), 1);
        lucie = avecId(new Utilisateur("lucie", "lucie@exemple.fr", "hash", "Lucie"), 2);
        admin = avecId(new Utilisateur("admin", "admin@exemple.fr", "hash", "Admin"), 3);
        velo = new Annonce(marie, "Vélo de ville", "Cadre acier, freins à changer", Etat.A_REPARER,
                new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, new Categorie("Divers", null, null));
    }

    @Test
    void signalerUneAnnonce() {
        Signalement signalement = Signalement.surAnnonce(lucie, velo, MotifSignalement.ARNAQUE, "  Demande un paiement  ");

        assertThat(signalement.getAnnonce()).isEqualTo(velo);
        assertThat(signalement.getUtilisateurSignale()).isNull();
        assertThat(signalement.concerneUneAnnonce()).isTrue();
        assertThat(signalement.getStatut()).isEqualTo(StatutSignalement.EN_ATTENTE);
        assertThat(signalement.getDescription()).isEqualTo("Demande un paiement");
        assertThat(signalement.estAuteur(2L)).isTrue();
        assertThat(signalement.estAuteur(1L)).isFalse();
        assertThat(ReflectionTestUtils.getField(signalement, "enAttente")).isEqualTo(Boolean.TRUE);
    }

    @Test
    void signalerSaPropreAnnonce_refuse() {
        assertThatThrownBy(() -> Signalement.surAnnonce(marie, velo, MotifSignalement.SPAM, null))
                .isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("propre annonce");
    }

    @Test
    void signalerUnUtilisateur() {
        Signalement signalement = Signalement.surUtilisateur(lucie, marie, MotifSignalement.COMPORTEMENT_ABUSIF, null);

        assertThat(signalement.getUtilisateurSignale()).isEqualTo(marie);
        assertThat(signalement.getAnnonce()).isNull();
        assertThat(signalement.concerneUneAnnonce()).isFalse();
        assertThat(signalement.getDescription()).isNull();
    }

    @Test
    void seSignalerSoiMeme_refuse() {
        assertThatThrownBy(() -> Signalement.surUtilisateur(lucie, lucie, MotifSignalement.SPAM, null))
                .isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("vous-même");
    }

    @Test
    void motifAutre_sansDescription_refuse() {
        assertThatThrownBy(() -> Signalement.surUtilisateur(lucie, marie, MotifSignalement.AUTRE, "   "))
                .isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("Précisez");
        assertThat(Signalement.surUtilisateur(lucie, marie, MotifSignalement.AUTRE, "Insultes").getDescription())
                .isEqualTo("Insultes");
    }

    @Test
    void traiter_decisionUniqueEtDefinitive() {
        Signalement signalement = Signalement.surAnnonce(lucie, velo, MotifSignalement.ARNAQUE, null);

        assertThat(signalement.traiter(StatutSignalement.RETENU, admin, MAINTENANT)).isTrue();
        assertThat(signalement.getStatut()).isEqualTo(StatutSignalement.RETENU);
        assertThat(signalement.getAdministrateurTraitant()).isEqualTo(admin);
        assertThat(signalement.getDateTraitement()).isEqualTo(MAINTENANT);
        assertThat(ReflectionTestUtils.getField(signalement, "enAttente")).isNull();

        // Même décision : sans effet. Autre décision : transition interdite.
        assertThat(signalement.traiter(StatutSignalement.RETENU, admin, MAINTENANT.plusSeconds(60))).isFalse();
        assertThat(signalement.getDateTraitement()).isEqualTo(MAINTENANT);
        assertThatThrownBy(() -> signalement.traiter(StatutSignalement.REJETE, admin, MAINTENANT))
                .isInstanceOf(TransitionInterditeException.class);
        assertThatThrownBy(() -> signalement.traiter(StatutSignalement.EN_ATTENTE, admin, MAINTENANT))
                .isInstanceOf(TransitionInterditeException.class);
    }

    @Test
    void transitions_autorisees() {
        assertThat(StatutSignalement.EN_ATTENTE.peutPasserA(StatutSignalement.RETENU)).isTrue();
        assertThat(StatutSignalement.EN_ATTENTE.peutPasserA(StatutSignalement.REJETE)).isTrue();
        assertThat(StatutSignalement.EN_ATTENTE.peutPasserA(StatutSignalement.EN_ATTENTE)).isFalse();
        assertThat(StatutSignalement.RETENU.peutPasserA(StatutSignalement.REJETE)).isFalse();
        assertThat(StatutSignalement.REJETE.peutPasserA(StatutSignalement.RETENU)).isFalse();
        assertThat(MotifSignalement.AUTRE.getLibelle()).isEqualTo("Autre motif");
        assertThat(StatutSignalement.REJETE.getLibelle()).isEqualTo("Rejeté");
    }
}
