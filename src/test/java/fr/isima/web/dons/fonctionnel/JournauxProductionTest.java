package fr.isima.web.dons.fonctionnel;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Journaux du profil {@code prod} : une ligne JSON par événement, au format ECS (Elastic
 * Common Schema), lisible par un collecteur sans expression régulière.
 * <p>
 * Spring Boot ne configure la journalisation qu'une fois par JVM, tant qu'aucun contexte n'est
 * fermé : les contextes des autres tests l'ont peut-être déjà configurée, au format texte. Le
 * test la libère donc, puis démarre une application minimale (ni base, ni serveur web) avec le
 * profil {@code prod}, qui la reconfigure d'après {@code application.yml} et
 * {@code application-prod.yml}, comme au démarrage du jar en production.
 */
@ExtendWith(OutputCaptureExtension.class)
class JournauxProductionTest {

    /** Source de l'application minimale : aucun composant, aucune auto-configuration. */
    static class Vide {
    }

    @Test
    void profilProd_uneLigneJsonParEvenementAuFormatEcs(CapturedOutput sortie) throws Exception {
        LoggingSystem.get(getClass().getClassLoader()).cleanUp();
        try (ConfigurableApplicationContext application = new SpringApplicationBuilder(Vide.class)
                .profiles("prod").web(WebApplicationType.NONE).bannerMode(Banner.Mode.OFF).run()) {
            LoggerFactory.getLogger(JournauxProductionTest.class).info("sonde de journalisation");
        }

        String ligne = sortie.getOut().lines().filter(l -> l.contains("sonde de journalisation"))
                .findFirst().orElseThrow();
        JsonNode evenement = new ObjectMapper().readTree(ligne);
        assertThat(evenement.path("message").asText()).as(ligne).isEqualTo("sonde de journalisation");
        assertThat(evenement.at("/log/level").asText()).as(ligne).isEqualTo("INFO");
        assertThat(evenement.at("/log/logger").asText()).as(ligne).isEqualTo(JournauxProductionTest.class.getName());
        assertThat(evenement.at("/service/name").asText()).as(ligne).isEqualTo("plateforme-dons");
        assertThat(evenement.at("/ecs/version").isTextual()).as(ligne).isTrue();
        assertThat(evenement.path("@timestamp").isTextual()).as(ligne).isTrue();
    }
}
