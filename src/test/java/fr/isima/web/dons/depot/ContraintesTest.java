package fr.isima.web.dons.depot;

import fr.isima.web.dons.FabriqueDonnees;
import fr.isima.web.dons.config.ConfigurationJpa;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.Lot;
import fr.isima.web.dons.domaine.Notification;
import fr.isima.web.dons.domaine.RechercheSauvegardee;
import fr.isima.web.dons.domaine.Utilisateur;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Contraintes d'intégrité portées par le schéma SQL (dernier rempart, quel que soit le code). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({ConfigurationJpa.class, FabriqueDonnees.class})
class ContraintesTest {

    @Autowired
    private FabriqueDonnees fabrique;

    @Autowired
    private DepotUtilisateur depotUtilisateur;

    @Autowired
    private DepotRechercheSauvegardee depotRecherche;

    @Autowired
    private DepotNotification depotNotification;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void pseudo_unique() {
        depotUtilisateur.saveAndFlush(new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie"));
        assertThatThrownBy(() -> depotUtilisateur.saveAndFlush(
                new Utilisateur("marie", "autre@exemple.fr", "hash", "Marie bis")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void email_unique_apresNormalisationDeLaCasse() {
        depotUtilisateur.saveAndFlush(new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie"));
        assertThatThrownBy(() -> depotUtilisateur.saveAndFlush(
                new Utilisateur("marie2", " MARIE@Exemple.fr ", "hash", "Marie bis")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rechercheSauvegardee_nomUniqueParProprietaire() {
        Utilisateur lucie = fabrique.utilisateur("lucie");
        Utilisateur karim = fabrique.utilisateur("karim");
        depotRecherche.saveAndFlush(new RechercheSauvegardee(lucie, "Vélos", new CritereRecherche(), Instant.now()));

        depotRecherche.saveAndFlush(new RechercheSauvegardee(karim, "Vélos", new CritereRecherche(), Instant.now()));
        assertThatThrownBy(() -> depotRecherche.saveAndFlush(
                new RechercheSauvegardee(lucie, "Vélos", new CritereRecherche(), Instant.now())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void notification_tripletDestinataireRechercheAnnonce_unique() {
        Utilisateur marie = fabrique.utilisateur("marie");
        Utilisateur lucie = fabrique.utilisateur("lucie");
        Annonce velo = fabrique.annonce(marie).titre("Vélo de ville").enregistrer();
        RechercheSauvegardee recherche = fabrique.recherche(lucie, "Vélos", new CritereRecherche());
        depotNotification.saveAndFlush(Notification.nouvelleAnnonce(recherche, velo));

        assertThat(depotNotification.existsByDestinataireIdAndRechercheIdAndAnnonceId(
                lucie.getId(), recherche.getId(), velo.getId())).isTrue();
        assertThatThrownBy(() -> depotNotification.saveAndFlush(Notification.nouvelleAnnonce(recherche, velo)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void conversation_exactementUnSujet() {
        Utilisateur marie = fabrique.utilisateur("marie");
        Utilisateur lucie = fabrique.utilisateur("lucie");
        Lot lot = fabrique.lot(marie, "Lot cuisine");
        Annonce velo = fabrique.annonce(marie).titre("Vélo de ville").enregistrer();
        fabrique.synchroniser();

        String insertion = """
                insert into conversation (annonce_id, lot_id, initiateur_id, destinataire_id,
                                          date_creation, dernier_message_le)
                values (?, ?, ?, ?, current_timestamp, current_timestamp)
                """;
        assertThatThrownBy(() -> jdbc.update(insertion, velo.getId(), lot.getId(), lucie.getId(), marie.getId()))
                .as("deux sujets").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insertion, null, null, lucie.getId(), marie.getId()))
                .as("aucun sujet").isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.update(insertion, velo.getId(), null, lucie.getId(), marie.getId())).isEqualTo(1);
        assertThatThrownBy(() -> jdbc.update(insertion, velo.getId(), null, lucie.getId(), marie.getId()))
                .as("une seule conversation par annonce et par demandeur")
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** Les conversations appartiennent aussi aux demandeurs : elles ne disparaissent pas avec le lot. */
    @Test
    void lotAvecConversations_nonSupprimable() {
        Utilisateur marie = fabrique.utilisateur("marie");
        Utilisateur lucie = fabrique.utilisateur("lucie");
        Lot lot = fabrique.lot(marie, "Lot cuisine");
        fabrique.synchroniser();
        jdbc.update("""
                insert into conversation (lot_id, initiateur_id, destinataire_id, date_creation, dernier_message_le)
                values (?, ?, ?, current_timestamp, current_timestamp)
                """, lot.getId(), lucie.getId(), marie.getId());

        assertThatThrownBy(() -> jdbc.update("delete from lot where id = ?", lot.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("select count(*) from conversation where lot_id = ?", Integer.class, lot.getId()))
                .isEqualTo(1);
    }
}
