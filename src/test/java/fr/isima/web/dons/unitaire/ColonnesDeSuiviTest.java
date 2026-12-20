package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.BlocageUtilisateur;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.Conversation;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.Message;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.Photo;
import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.domaine.Zone;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Colonnes ajoutées par V6 : compte actif, date de lecture, empreinte de photo ; blocage. */
class ColonnesDeSuiviTest {

    private static final Instant MAINTENANT = Instant.parse("2026-12-19T10:00:00Z");

    private static <T> T avecId(T entite, long id) {
        ReflectionTestUtils.setField(entite, "id", id);
        return entite;
    }

    @Test
    void suspension_desactiveEtRevoqueLesJetons() {
        Utilisateur marie = new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie");
        assertThat(marie.isActif()).isTrue();
        int version = marie.getVersionCompte();

        marie.suspendre();
        assertThat(marie.isActif()).isFalse();
        assertThat(marie.getVersionCompte()).isEqualTo(version + 1);

        marie.suspendre();
        assertThat(marie.getVersionCompte()).as("une seule révocation").isEqualTo(version + 1);
    }

    @Test
    void message_premiereLectureSeuleDatee() {
        Utilisateur marie = avecId(new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie"), 1);
        Utilisateur lucie = avecId(new Utilisateur("lucie", "lucie@exemple.fr", "hash", "Lucie"), 2);
        Annonce velo = new Annonce(marie, "Vélo de ville", "Cadre acier, freins à changer", Etat.A_REPARER,
                new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, new Categorie("Divers", null, null));
        Message message = new Message(Conversation.surAnnonce(velo, lucie), lucie, "Toujours disponible ?");
        assertThat(message.isLu()).isFalse();
        assertThat(message.getDateLecture()).isNull();

        message.marquerLu(MAINTENANT);
        message.marquerLu(MAINTENANT.plusSeconds(60));

        assertThat(message.isLu()).isTrue();
        assertThat(message.getDateLecture()).isEqualTo(MAINTENANT);
    }

    @Test
    void photo_empreinteSha256() {
        // Valeur de référence : SHA-256("abc") (FIPS 180-2).
        assertThat(Photo.empreinteSha256("abc".getBytes(StandardCharsets.US_ASCII)))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");

        Utilisateur marie = new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie");
        Annonce velo = new Annonce(marie, "Vélo de ville", "Cadre acier, freins à changer", Etat.A_REPARER,
                new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, new Categorie("Divers", null, null));
        velo.changerStatut(StatutAnnonce.PUBLIEE, MAINTENANT);
        Photo photo = velo.ajouterPhoto(fr.isima.web.dons.domaine.FormatPhoto.PNG, 3, "a".repeat(64), MAINTENANT);

        assertThat(photo.getEmpreinteSha256()).isEqualTo("a".repeat(64));
        assertThat(velo.contientPhoto("a".repeat(64))).isTrue();
        assertThat(velo.contientPhoto("b".repeat(64))).isFalse();
    }

    @Test
    void blocage_deSoiMeme_refuse() {
        Utilisateur marie = avecId(new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie"), 1);
        Utilisateur lucie = avecId(new Utilisateur("lucie", "lucie@exemple.fr", "hash", "Lucie"), 2);

        BlocageUtilisateur blocage = new BlocageUtilisateur(marie, lucie);
        assertThat(blocage.getId().getBloqueurId()).isEqualTo(1L);
        assertThat(blocage.getId().getBloqueId()).isEqualTo(2L);
        assertThat(blocage.getBloqueur()).isEqualTo(marie);
        assertThat(blocage.getBloque()).isEqualTo(lucie);
        assertThat(blocage.isNew()).isTrue();
        assertThat(blocage).isEqualTo(new BlocageUtilisateur(marie, lucie)).isNotEqualTo(new BlocageUtilisateur(lucie, marie));

        assertThatThrownBy(() -> new BlocageUtilisateur(marie, marie))
                .isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("vous-même");
    }
}
