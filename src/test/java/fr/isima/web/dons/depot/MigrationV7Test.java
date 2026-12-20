package fr.isima.web.dons.depot;

import org.flywaydb.core.Flyway;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Migration V7 appliquée à une base déjà en service (schéma V6 et données) : la date
 * du don est reprise, les notifications de message en double sont marquées lues, et
 * rien n'est supprimé. Base dédiée, migrée par Flyway sans Spring : H2 en mode
 * PostgreSQL ici, un vrai PostgreSQL dans {@link MigrationV7PostgresqlTest}.
 */
class MigrationV7Test {

    private static final Timestamp DONNEE_LE = Timestamp.valueOf("2026-10-08 17:00:00");

    private DataSource source;
    private JdbcTemplate jdbc;

    /** Base vide, propre au test. */
    DataSource nouvelleBase() {
        JdbcDataSource h2 = new JdbcDataSource();
        h2.setURL("jdbc:h2:mem:migration-v7-" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1");
        return h2;
    }

    @BeforeEach
    void baseEnV6() {
        source = nouvelleBase();
        flyway("6").migrate();
        jdbc = new JdbcTemplate(source);
    }

    private Flyway flyway(String cible) {
        return Flyway.configure().dataSource(source).locations("classpath:db/migration").target(cible).load();
    }

    @Test
    void donneesExistantes_repriseSansPerte() {
        long marie = utilisateur("marie");
        long lucie = utilisateur("lucie");
        long canape = annonce("Canapé trois places", "DONNEE", marie, lucie);
        long velo = annonce("Vélo de ville", "PUBLIEE", marie, null);
        jdbc.update("""
                insert into conversation (annonce_id, initiateur_id, destinataire_id, date_creation, dernier_message_le)
                values (?, ?, ?, current_timestamp, current_timestamp)
                """, velo, lucie, marie);
        long conversation = jdbc.queryForObject("select id from conversation", Long.class);
        // Trois notifications non lues pour la même conversation (envois simultanés avant V7), une lue.
        for (boolean lue : new boolean[]{true, false, false, false}) {
            jdbc.update("""
                    insert into notification (destinataire_id, type, conversation_id, date_creation, lue)
                    values (?, 'NOUVEAU_MESSAGE', ?, current_timestamp, ?)
                    """, marie, conversation, lue);
        }
        long plusRecente = jdbc.queryForObject("select max(id) from notification", Long.class);

        flyway("7").migrate();

        assertThat(jdbc.queryForObject("select date_don from annonce where id = ?", Timestamp.class, canape))
                .as("date du don reprise de la dernière modification").isEqualTo(DONNEE_LE);
        assertThat(jdbc.queryForObject("select date_don from annonce where id = ?", Timestamp.class, velo)).isNull();

        List<Map<String, Object>> nonLues = jdbc.queryForList(
                "select id, conversation_non_lue_id from notification where lue = false");
        assertThat(nonLues).hasSize(1);
        assertThat(nonLues.getFirst()).containsEntry("id", plusRecente)
                .containsEntry("conversation_non_lue_id", conversation);
        assertThat(jdbc.queryForObject("select count(*) from notification", Integer.class))
                .as("aucune notification supprimée").isEqualTo(4);
        assertThat(jdbc.queryForObject(
                "select count(*) from notification where lue = true and version = 1", Integer.class))
                .as("doublons marqués lus, version incrémentée (ETag renouvelé)").isEqualTo(2);
    }

    private long utilisateur(String pseudo) {
        jdbc.update("""
                insert into utilisateur (pseudo, email, mot_de_passe_hash, nom_affichage, date_inscription,
                                         date_modification)
                values (?, ?, 'hash', ?, current_timestamp, current_timestamp)
                """, pseudo, pseudo + "@exemple.fr", pseudo);
        return jdbc.queryForObject("select id from utilisateur where pseudo = ?", Long.class, pseudo);
    }

    private long annonce(String titre, String statut, long donneur, Long reservataire) {
        jdbc.update("""
                insert into annonce (titre, description, etat, mode_remise, statut, date_creation,
                                     date_publication, date_modification, zone_code_postal, zone_ville,
                                     zone_departement, donneur_id, reservataire_id)
                values (?, 'Description de l''objet', 'USAGE', 'MAIN_PROPRE', ?, timestamp '2026-10-01 09:00:00',
                        timestamp '2026-10-01 09:10:00', ?, '69003', 'Lyon', '69', ?, ?)
                """, titre, statut, DONNEE_LE, donneur, reservataire);
        return jdbc.queryForObject("select id from annonce where titre = ?", Long.class, titre);
    }
}
