package fr.isima.web.dons.fonctionnel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import fr.isima.web.dons.BasePostgresql;
import fr.isima.web.dons.domaine.Utilisateur;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Le parcours complet de {@link ParcoursCompletTest} (hérité), rejoué sur un vrai PostgreSQL 17,
 * l'image de {@code docker-compose.prod.yml}, au lieu de H2 en mode PostgreSQL : migrations
 * Flyway, entités validées par Hibernate ({@code ddl-auto=validate}), recherches et écritures.
 * <p>
 * Exige Docker : sans lui, la classe est ignorée (et signalée comme telle), pas en échec.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(BasePostgresql.class)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
@DirtiesContext
class PostgresqlTest extends ParcoursCompletTest {

    @Test
    void migrations_toutesAppliqueesSurPostgreSQL17() {
        assertThat(jdbc.queryForObject("show server_version", String.class)).startsWith("17.");
        assertThat(jdbc.queryForList(
                "select version from flyway_schema_history where success order by installed_rank", String.class))
                .containsExactly("1", "2", "3", "4", "5", "6", "7");
    }

    /**
     * {@code lower()} de PostgreSQL sur des majuscules accentuées, et jokers {@code %} et
     * {@code _} saisis par l'utilisateur pris littéralement ({@code LIKE … ESCAPE}).
     */
    @Test
    void recherche_casseAccentsEtJokers() throws Exception {
        enTransaction(() -> {
            Utilisateur marie = fabrique.utilisateur("marie");
            for (String titre : new String[]{"ÉTAGÈRE en chêne", "Pelote 100% laine", "Pelotes 1000 laines",
                    "Câble a_b", "Câble axb"}) {
                fabrique.annonce(marie).titre(titre).enregistrer();
            }
        });

        assertThat(titresTrouves("étagère")).containsExactly("ÉTAGÈRE en chêne");
        assertThat(titresTrouves("100%")).containsExactly("Pelote 100% laine");
        assertThat(titresTrouves("a_b")).containsExactly("Câble a_b");
    }

    private List<String> titresTrouves(String texte) throws Exception {
        String corps = mvc.perform(get("/annonces").queryParam("texte", texte).accept("application/hal+json"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(corps, "$._embedded.annonces[*].titre");
    }
}
