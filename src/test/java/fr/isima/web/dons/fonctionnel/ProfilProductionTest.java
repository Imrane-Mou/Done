package fr.isima.web.dons.fonctionnel;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Le profil {@code prod} tel quel, configuré uniquement par variables
 * d'environnement. La base PostgreSQL est remplacée ici par H2 en mode PostgreSQL
 * (même SQL Flyway) : seule l'URL change, aucun code.
 */
@SpringBootTest(properties = {
        "BDD_URL=jdbc:h2:mem:prod-${random.uuid};MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "BDD_UTILISATEUR=sa",
        "BDD_MOTDEPASSE=",
        "CLE_SECRETE=une-cle-de-production-tiree-au-hasard-0123456789"
})
@AutoConfigureMockMvc
@ActiveProfiles("prod")
class ProfilProductionTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void migrations_referenceSansJeuDeDemonstration() {
        assertThat(jdbc.queryForObject("select count(*) from mot_cle", Integer.class)).isGreaterThanOrEqualTo(30);
        // Le jeu de démonstration (V900 : 28 annonces, 2 lots) n'est chargé qu'en dev.
        assertThat(jdbc.queryForObject("select count(*) from annonce", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from lot", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where version = '900'",
                Integer.class)).isZero();
    }

    @Test
    void sondesDuRepartiteur_livenessReadinessEtInfo() throws Exception {
        for (String sonde : new String[]{"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"}) {
            mvc.perform(get(sonde))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andExpect(jsonPath("$.components").doesNotExist());
        }
        mvc.perform(get("/actuator/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.application.nom").value("plateforme-dons"))
                .andExpect(jsonPath("$.application.version").value("1.0.0-SNAPSHOT"));
    }

    @Test
    void cookieDeJeton_secure() throws Exception {
        mvc.perform(post("/utilisateurs").contentType(MediaType.APPLICATION_JSON).content("""
                        {"pseudo":"marie","email":"marie@exemple.fr","motDePasse":"un-mot-de-passe","nomAffichage":"Marie"}
                        """))
                .andExpect(status().isCreated());
        mvc.perform(post("/jetons").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pseudo\":\"marie\",\"motDePasse\":\"un-mot-de-passe\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Secure")));
    }

    @Test
    void consoleH2_indisponible() throws Exception {
        int statut = mvc.perform(get("/h2-console/").accept(MediaType.TEXT_HTML)).andReturn().getResponse().getStatus();
        assertThat(statut).isNotEqualTo(200);
    }
}
