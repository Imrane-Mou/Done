package fr.isima.web.dons.depot;

import fr.isima.web.dons.FabriqueDonnees;
import fr.isima.web.dons.config.ConfigurationJpa;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.Utilisateur;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Contraintes des tables et colonnes de la migration V6, éprouvées en SQL direct :
 * elles tiennent même si le code Java est contourné ou fautif.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({ConfigurationJpa.class, FabriqueDonnees.class})
class ContraintesModeleTest {

    private static final String SIGNALEMENT = """
            insert into signalement (motif, description, statut, date_creation, date_traitement,
                                     auteur_id, annonce_id, utilisateur_signale_id, administrateur_traitant_id, en_attente)
            values (?, ?, ?, current_timestamp, ?, ?, ?, ?, ?, ?)
            """;
    private static final String AVIS = """
            insert into avis (note, date_creation, auteur_id, destinataire_id, annonce_id)
            values (?, current_timestamp, ?, ?, ?)
            """;

    @Autowired
    private FabriqueDonnees fabrique;

    /** Chaque écriture a son point de sauvegarde : les mêmes tests valent pour PostgreSQL. */
    private JdbcTemplate jdbc;

    @Autowired
    void sourceDeDonnees(DataSource source) {
        jdbc = new EcrituresIsolees(source);
    }

    private Utilisateur marie;
    private Utilisateur lucie;
    private Utilisateur admin;
    private Annonce velo;

    @BeforeEach
    void preparer() {
        marie = fabrique.utilisateur("marie");
        lucie = fabrique.utilisateur("lucie");
        admin = fabrique.utilisateur("admin");
        velo = fabrique.annonce(marie).titre("Vélo de ville").enregistrer();
        fabrique.synchroniser();
    }

    // ---------------------------------------------------------------- catégories

    @Test
    void categorie_nomUnique_etJamaisSaPropreParente() {
        assertThatThrownBy(() -> jdbc.update("insert into categorie (nom) values ('Meubles')"))
                .as("nom déjà pris (données de référence)").isInstanceOf(DataIntegrityViolationException.class);

        jdbc.update("insert into categorie (nom) values ('Essai')");
        Long id = jdbc.queryForObject("select id from categorie where nom = 'Essai'", Long.class);
        assertThatThrownBy(() -> jdbc.update("update categorie set categorie_parent_id = id where id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update categorie set categorie_parent_id = 999999 where id = ?", id))
                .as("parent inexistant").isInstanceOf(DataIntegrityViolationException.class);
    }

    /** Les insertions qui ignorent la catégorie (jeu de données V900) rejoignent « Divers ». */
    @Test
    void annonce_categorieParDefaut_etObligatoire() {
        jdbc.update("""
                insert into annonce (titre, description, etat, mode_remise, date_creation, date_modification,
                                     zone_code_postal, zone_ville, zone_departement, donneur_id)
                values ('Table basse', 'Table basse en chêne', 'BON_ETAT', 'MAIN_PROPRE', current_timestamp,
                        current_timestamp, '63000', 'Clermont-Ferrand', '63', ?)
                """, marie.getId());
        assertThat(jdbc.queryForObject("select categorie_id from annonce where titre = 'Table basse'", Long.class))
                .isEqualTo(Categorie.ID_PAR_DEFAUT);
        assertThatThrownBy(() -> jdbc.update("update annonce set categorie_id = null where id = ?", velo.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---------------------------------------------------------------- signalements

    @Test
    void signalement_exactementUneCible_etPasSoiMeme() {
        assertThatThrownBy(() -> jdbc.update(SIGNALEMENT, "SPAM", null, "EN_ATTENTE", null,
                lucie.getId(), null, null, null, true)).as("aucune cible")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(SIGNALEMENT, "SPAM", null, "EN_ATTENTE", null,
                lucie.getId(), velo.getId(), marie.getId(), null, true)).as("deux cibles")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(SIGNALEMENT, "SPAM", null, "EN_ATTENTE", null,
                lucie.getId(), null, lucie.getId(), null, true)).as("soi-même")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(SIGNALEMENT, "AUTRE", null, "EN_ATTENTE", null,
                lucie.getId(), null, marie.getId(), null, true)).as("motif « autre » sans description")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.update(SIGNALEMENT, "SPAM", null, "EN_ATTENTE", null,
                lucie.getId(), null, marie.getId(), null, true)).isEqualTo(1);
    }

    @Test
    void signalement_unSeulEnAttenteParAuteurEtCible() {
        jdbc.update(SIGNALEMENT, "ARNAQUE", null, "EN_ATTENTE", null, lucie.getId(), velo.getId(), null, null, true);
        assertThatThrownBy(() -> jdbc.update(SIGNALEMENT, "SPAM", null, "EN_ATTENTE", null,
                lucie.getId(), velo.getId(), null, null, true))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Une autre cible, ou un autre auteur : accepté.
        jdbc.update(SIGNALEMENT, "SPAM", null, "EN_ATTENTE", null, lucie.getId(), null, marie.getId(), null, true);
        jdbc.update(SIGNALEMENT, "SPAM", null, "EN_ATTENTE", null, admin.getId(), velo.getId(), null, null, true);
        assertThatThrownBy(() -> jdbc.update(SIGNALEMENT, "SPAM", null, "EN_ATTENTE", null,
                lucie.getId(), null, marie.getId(), null, true)).as("même membre signalé")
                .isInstanceOf(DataIntegrityViolationException.class);

        // Une fois le premier traité, la même cible peut être signalée de nouveau.
        jdbc.update("""
                update signalement set statut = 'RETENU', date_traitement = current_timestamp,
                       administrateur_traitant_id = ?, en_attente = null
                where auteur_id = ? and annonce_id = ?
                """, admin.getId(), lucie.getId(), velo.getId());
        jdbc.update(SIGNALEMENT, "SPAM", null, "EN_ATTENTE", null, lucie.getId(), velo.getId(), null, null, true);
        jdbc.update("""
                update signalement set statut = 'REJETE', date_traitement = current_timestamp,
                       administrateur_traitant_id = ?, en_attente = null
                where auteur_id = ? and annonce_id = ? and statut = 'EN_ATTENTE'
                """, admin.getId(), lucie.getId(), velo.getId());
        assertThat(jdbc.queryForObject("select count(*) from signalement where auteur_id = ? and annonce_id = ?",
                Integer.class, lucie.getId(), velo.getId())).as("deux signalements traités coexistent").isEqualTo(2);
    }

    @Test
    void signalement_traitementCoherent() {
        Timestamp maintenant = Timestamp.from(Instant.now());
        assertThatThrownBy(() -> jdbc.update(SIGNALEMENT, "SPAM", null, "RETENU", null,
                lucie.getId(), velo.getId(), null, null, null)).as("traité sans date ni administrateur")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(SIGNALEMENT, "SPAM", null, "RETENU", maintenant,
                lucie.getId(), velo.getId(), null, admin.getId(), true)).as("traité mais encore marqué en attente")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(SIGNALEMENT, "SPAM", null, "EN_ATTENTE", null,
                lucie.getId(), velo.getId(), null, null, null)).as("en attente sans la marque")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(SIGNALEMENT, "SPAM", null, "EN_ATTENTE", maintenant,
                lucie.getId(), velo.getId(), null, admin.getId(), true)).as("en attente mais daté")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(SIGNALEMENT, "SPAM", null, "CLOS", maintenant,
                lucie.getId(), velo.getId(), null, admin.getId(), null)).as("statut inconnu")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.update(SIGNALEMENT, "SPAM", null, "REJETE", maintenant,
                lucie.getId(), velo.getId(), null, admin.getId(), null)).isEqualTo(1);
    }

    // ---------------------------------------------------------------- avis

    @Test
    void avis_noteDe1A5_pasDAutoEvaluation_unParDonEtParAuteur() {
        assertThatThrownBy(() -> jdbc.update(AVIS, 0, lucie.getId(), marie.getId(), velo.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(AVIS, 6, lucie.getId(), marie.getId(), velo.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(AVIS, 5, lucie.getId(), lucie.getId(), velo.getId()))
                .as("auto-évaluation").isInstanceOf(DataIntegrityViolationException.class);

        jdbc.update(AVIS, 5, lucie.getId(), marie.getId(), velo.getId());
        jdbc.update(AVIS, 4, marie.getId(), lucie.getId(), velo.getId());
        assertThatThrownBy(() -> jdbc.update(AVIS, 3, lucie.getId(), marie.getId(), velo.getId()))
                .as("second avis du même auteur sur le même don").isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---------------------------------------------------------------- blocages

    @Test
    void blocage_pasDeSoiMeme_niDeDoublon() {
        String blocage = "insert into blocage_utilisateur (bloqueur_id, bloque_id, date_blocage) values (?, ?, current_timestamp)";
        assertThatThrownBy(() -> jdbc.update(blocage, marie.getId(), marie.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update(blocage, marie.getId(), lucie.getId());
        jdbc.update(blocage, lucie.getId(), marie.getId());
        assertThatThrownBy(() -> jdbc.update(blocage, marie.getId(), lucie.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---------------------------------------------------------------- colonnes de suivi

    @Test
    void message_nonLu_sansDateDeLecture() {
        jdbc.update("""
                insert into conversation (annonce_id, initiateur_id, destinataire_id, date_creation, dernier_message_le)
                values (?, ?, ?, current_timestamp, current_timestamp)
                """, velo.getId(), lucie.getId(), marie.getId());
        Long conversation = jdbc.queryForObject("select id from conversation", Long.class);
        String message = """
                insert into message (conversation_id, auteur_id, contenu, date_envoi, lu, date_lecture)
                values (?, ?, 'Bonjour', current_timestamp, ?, ?)
                """;
        Timestamp maintenant = Timestamp.from(Instant.now());

        assertThatThrownBy(() -> jdbc.update(message, conversation, lucie.getId(), false, maintenant))
                .isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update(message, conversation, lucie.getId(), true, maintenant);
        jdbc.update(message, conversation, lucie.getId(), true, null);
        jdbc.update(message, conversation, lucie.getId(), false, null);
    }

    @Test
    void photo_memeEmpreinte_uneFoisParAnnonce() {
        Annonce table = fabrique.annonce(marie).titre("Table basse").enregistrer();
        fabrique.synchroniser();
        String photo = """
                insert into photo (annonce_id, format, taille, date_ajout, empreinte_sha256)
                values (?, 'PNG', 10, current_timestamp, ?)
                """;
        String empreinte = "a".repeat(64);

        jdbc.update(photo, velo.getId(), empreinte);
        assertThatThrownBy(() -> jdbc.update(photo, velo.getId(), empreinte))
                .isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update(photo, table.getId(), empreinte);
        // Photos antérieures à V6 : empreinte inconnue, sans conflit entre elles.
        jdbc.update(photo, velo.getId(), null);
        jdbc.update(photo, velo.getId(), null);
        assertThatThrownBy(() -> jdbc.update(photo, velo.getId(), "trop-court"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
