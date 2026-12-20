package fr.isima.web.dons.depot;

import fr.isima.web.dons.FabriqueDonnees;
import fr.isima.web.dons.config.ConfigurationJpa;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Lot;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Contraintes de la migration V7 sur les tables existantes, éprouvées en SQL direct :
 * elles tiennent même si le code Java est contourné ou fautif.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({ConfigurationJpa.class, FabriqueDonnees.class})
class ContraintesIntegriteTest {

    private static final String CONVERSATION = """
            insert into conversation (annonce_id, lot_id, initiateur_id, destinataire_id,
                                      date_creation, dernier_message_le)
            values (?, ?, ?, ?, current_timestamp, current_timestamp)
            """;
    private static final String NOTIFICATION_MESSAGE = """
            insert into notification (destinataire_id, type, conversation_id, date_creation, lue,
                                      conversation_non_lue_id)
            values (?, 'NOUVEAU_MESSAGE', ?, current_timestamp, ?, ?)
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
    private Utilisateur paul;
    private Annonce velo;
    private Lot lotDePaul;
    private Lot lotDeMarie;

    @BeforeEach
    void preparer() {
        marie = fabrique.utilisateur("marie");
        lucie = fabrique.utilisateur("lucie");
        paul = fabrique.utilisateur("paul");
        velo = fabrique.annonce(marie).titre("Vélo de ville").enregistrer();
        lotDePaul = fabrique.lot(paul, "Lot de cuisine");
        lotDeMarie = fabrique.lot(marie, "Lot de Marie");
        fabrique.synchroniser();
    }

    // ---------------------------------------------------------------- conversations

    /** Le destinataire est le donneur du sujet : la paire (demandeur, donneur) n'a qu'une conversation par sujet. */
    @Test
    void conversation_destinataireDonneurDuSujet() {
        assertThatThrownBy(() -> jdbc.update(CONVERSATION, velo.getId(), null, marie.getId(), lucie.getId()))
                .as("rôles inversés : le donneur ouvrirait une seconde conversation avec Lucie")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(CONVERSATION, velo.getId(), null, lucie.getId(), paul.getId()))
                .as("destinataire étranger à l'annonce").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(CONVERSATION, null, lotDePaul.getId(), lucie.getId(), marie.getId()))
                .as("destinataire étranger au lot").isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbc.update(CONVERSATION, velo.getId(), null, lucie.getId(), marie.getId())).isEqualTo(1);
        assertThat(jdbc.update(CONVERSATION, null, lotDePaul.getId(), lucie.getId(), paul.getId())).isEqualTo(1);
    }

    // ---------------------------------------------------------------- annonces

    @Test
    void annonce_lotDuMemeDonneurSeulement() {
        assertThatThrownBy(() -> jdbc.update("update annonce set lot_id = ? where id = ?",
                lotDePaul.getId(), velo.getId())).isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbc.update("update annonce set lot_id = ? where id = ?", lotDeMarie.getId(), velo.getId()))
                .isEqualTo(1);
        assertThatThrownBy(() -> jdbc.update("delete from lot where id = ?", lotDeMarie.getId()))
                .as("un lot n'est plus supprimé (V5) : la base refuse s'il contient des annonces")
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void annonce_beneficiaireSeulementApresReservation_etJamaisLeDonneur() {
        assertThatThrownBy(() -> jdbc.update("update annonce set reservataire_id = ? where id = ?",
                lucie.getId(), velo.getId())).as("annonce seulement publiée")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update annonce set statut = 'RESERVEE', reservataire_id = ? where id = ?",
                marie.getId(), velo.getId())).as("le donneur lui-même")
                .isInstanceOf(DataIntegrityViolationException.class);

        for (String statut : new String[]{"RESERVEE", "DONNEE", "RETIREE"}) {
            assertThat(jdbc.update("update annonce set statut = ?, reservataire_id = ? where id = ?",
                    statut, lucie.getId(), velo.getId())).as(statut).isEqualTo(1);
        }
    }

    @Test
    void annonce_dateDuDonSurAnnonceDonneeOuRetireeSeulement() {
        assertThatThrownBy(() -> jdbc.update("update annonce set date_don = current_timestamp where id = ?",
                velo.getId())).as("annonce publiée").isInstanceOf(DataIntegrityViolationException.class);

        jdbc.update("update annonce set statut = 'DONNEE', date_don = current_timestamp where id = ?", velo.getId());
        assertThat(jdbc.update("update annonce set statut = 'RETIREE' where id = ?", velo.getId()))
                .as("retirée après le don : la date reste").isEqualTo(1);
        assertThat(jdbc.queryForObject("select date_don from annonce where id = ?", java.sql.Timestamp.class,
                velo.getId())).isNotNull();
    }

    // ---------------------------------------------------------------- notifications

    @Test
    void notification_auPlusUneNonLueParConversationEtDestinataire() {
        Long conversation = conversationDeLucieAvecMarie();

        jdbc.update(NOTIFICATION_MESSAGE, marie.getId(), conversation, false, conversation);
        assertThatThrownBy(() -> jdbc.update(NOTIFICATION_MESSAGE, marie.getId(), conversation, false, conversation))
                .as("seconde notification non lue").isInstanceOf(DataIntegrityViolationException.class);

        jdbc.update("update notification set lue = true, conversation_non_lue_id = null");
        assertThat(jdbc.update(NOTIFICATION_MESSAGE, marie.getId(), conversation, false, conversation))
                .as("la première est lue : une nouvelle peut naître").isEqualTo(1);
        assertThat(jdbc.update(NOTIFICATION_MESSAGE, lucie.getId(), conversation, false, conversation))
                .as("autre destinataire").isEqualTo(1);
    }

    /**
     * La clé ne figure que sur une notification de message non lue, égale à sa conversation.
     * Une notification non lue sans clé reste acceptée (insertions antérieures à V7) : c'est
     * le code qui pose toujours la clé (cf. {@code CorrespondanceSchemaTest}).
     */
    @Test
    void notification_cleNonLueCoherenteAvecLEtat() {
        Long conversation = conversationDeLucieAvecMarie();

        assertThatThrownBy(() -> jdbc.update(NOTIFICATION_MESSAGE, marie.getId(), conversation, true, conversation))
                .as("lue avec clé : bloquerait la notification suivante")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(NOTIFICATION_MESSAGE, marie.getId(), conversation, false, conversation + 1))
                .as("clé d'une autre conversation").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("""
                insert into notification (destinataire_id, type, annonce_id, date_creation, lue,
                                          conversation_non_lue_id)
                values (?, 'ANNONCE_RESERVEE', ?, current_timestamp, false, ?)
                """, lucie.getId(), velo.getId(), conversation))
                .as("autre type de notification").isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.update(NOTIFICATION_MESSAGE, marie.getId(), conversation, true, null)).isEqualTo(1);
        assertThat(jdbc.update(NOTIFICATION_MESSAGE, marie.getId(), conversation, false, null))
                .as("insertion antérieure à V7").isEqualTo(1);
    }

    private Long conversationDeLucieAvecMarie() {
        jdbc.update(CONVERSATION, velo.getId(), null, lucie.getId(), marie.getId());
        return jdbc.queryForObject("select id from conversation", Long.class);
    }

}
