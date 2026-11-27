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

    @Test
    void jeuDeDonnees_identitesPasEcrasees_insertionPossible() {
        jdbc.update("""
                insert into mot_cle (libelle) values ('nouveau-mot-cle')
                """);
        assertThat(compter("select count(*) from mot_cle where libelle = 'nouveau-mot-cle'")).isEqualTo(1);
    }
}
