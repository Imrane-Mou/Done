package fr.isima.web.dons.depot;

import fr.isima.web.dons.config.ConfigurationJpa;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Le jeu de démonstration (V900) doit toujours s'appliquer sur le schéma courant :
 * ce test rejoue les migrations du profil {@code dev}.
 */
@DataJpaTest(properties = {
        "spring.flyway.locations=classpath:db/migration,classpath:db/migration-dev",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(ConfigurationJpa.class)
class JeuDeDonneesDevTest {

    @Autowired
    private JdbcTemplate jdbc;

    private int compter(String sql) {
        Integer nombre = jdbc.queryForObject(sql, Integer.class);
        return nombre == null ? 0 : nombre;
    }

    @Test
    void jeuDeDonnees_volumesAttendus() {
        assertThat(compter("select count(*) from utilisateur")).isEqualTo(4);
        assertThat(compter("select count(*) from annonce")).isGreaterThanOrEqualTo(25);
        assertThat(compter("select count(*) from lot")).isEqualTo(2);
        assertThat(compter("select count(*) from recherche_sauvegardee")).isEqualTo(2);
        assertThat(compter("select count(*) from conversation")).isEqualTo(1);
        assertThat(compter("select count(*) from message")).isEqualTo(3);
    }

    @Test
    void jeuDeDonnees_annoncesSansMotCleAucune() {
        assertThat(compter("""
                select count(*) from annonce a
                where not exists (select 1 from annonce_mot_cle am where am.annonce_id = a.id)
                """)).isZero();
    }

    @Test
    void jeuDeDonnees_invariantDuLot_respecte() {
        assertThat(compter("""
                select count(*) from annonce a join lot l on l.id = a.lot_id
                where a.donneur_id <> l.donneur_id
                """)).isZero();
        assertThat(compter("select count(*) from annonce where lot_id is not null")).isEqualTo(6);
    }

    @Test
    void jeuDeDonnees_departementsDerivesCoherents() {
        assertThat(compter("""
                select count(*) from annonce
                where zone_departement <> substring(zone_code_postal, 1, 2)
                  and zone_code_postal not like '20%'
                """)).isZero();
        assertThat(compter("select count(*) from annonce where zone_departement = '2A'")).isEqualTo(1);
    }

    /** V903 : le jeu de démonstration respecte les invariants que le code garantit depuis V7. */
    @Test
    void jeuDeDonnees_repriseV7() {
        assertThat(compter("select count(*) from annonce where statut = 'DONNEE' and date_don is null")).isZero();
        assertThat(compter("select count(*) from annonce where statut = 'DONNEE'")).isEqualTo(1);
        assertThat(compter("""
                select count(*) from notification
                where type = 'NOUVEAU_MESSAGE' and lue = false and conversation_non_lue_id is null
                """)).isZero();
        assertThat(compter("select count(*) from notification where conversation_non_lue_id is not null"))
                .isEqualTo(1);
    }

    /** V902 classe chaque annonce de démonstration ; aucune ne reste dans « Divers ». */
    @Test
    void jeuDeDonnees_annoncesClasseesParCategorie() {
        assertThat(compter("select count(*) from annonce where categorie_id = 1")).isZero();
        assertThat(compter("""
                select count(*) from annonce a join categorie c on c.id = a.categorie_id
                where a.titre = 'Vélo de ville à réviser' and c.nom = 'Sport et vélo'
                """)).isEqualTo(1);
    }

    @Test
    void jeuDeDonnees_photos_uneParAnnonceSaufLaPoussette_octetsCompletsEtJpeg() {
        assertThat(compter("select count(*) from photo")).isEqualTo(27);
        assertThat(compter("select count(*) from photo_contenu")).isEqualTo(27);
        assertThat(compter("""
                select count(*) from annonce a
                where not exists (select 1 from photo p where p.annonce_id = a.id)
                """)).isEqualTo(compter("select count(*) from annonce") - 27);
        assertThat(compter("""
                select count(*) from photo p join annonce a on a.id = p.annonce_id where a.titre = 'Poussette canne'
                """)).isZero();
        // Taille déclarée = octets réellement chargés, et signature JPEG (FF D8 FF) en tête.
        assertThat(compter("""
                select count(*) from photo p join photo_contenu c on c.photo_id = p.id
                where p.taille <> octet_length(c.octets) or p.taille > 2097152
                """)).isZero();
        byte[] octets = jdbc.queryForObject("select octets from photo_contenu fetch first 1 rows only", byte[].class);
        assertThat(octets).startsWith((byte) 0xFF, (byte) 0xD8, (byte) 0xFF);
        // La table de travail de la migration ne subsiste pas.
        assertThat(compter("""
                select count(*) from information_schema.tables where lower(table_name) = 'photo_demo'
                """)).isZero();
    }

    @Test
    void jeuDeDonnees_identitesPasEcrasees_insertionPossible() {
        jdbc.update("""
                insert into mot_cle (libelle) values ('nouveau-mot-cle')
                """);
        assertThat(compter("select count(*) from mot_cle where libelle = 'nouveau-mot-cle'")).isEqualTo(1);
    }
}
