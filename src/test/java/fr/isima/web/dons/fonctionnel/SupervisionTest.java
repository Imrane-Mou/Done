package fr.isima.web.dons.fonctionnel;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import fr.isima.web.dons.domaine.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/**
 * Supervision : les sondes ({@code health}, {@code info}) sont publiques, les métriques
 * réservées à l'administrateur ; aucun autre point d'accès de l'actuator n'est exposé.
 */
class SupervisionTest extends TestFonctionnelBase {

    @BeforeEach
    void preparer() {
        fabrique.utilisateur("marie");
        fabrique.utilisateur("alice").ajouterRole(Role.ADMIN);
        fabrique.synchroniser();
    }

    @Test
    void metriques_administrateur200_utilisateur403_anonyme401() throws Exception {
        mvc.perform(get("/actuator/metrics").header(HttpHeaders.AUTHORIZATION, bearer("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.names", hasItem("jvm.memory.used")));
        mvc.perform(get("/actuator/metrics/jvm.memory.used").header(HttpHeaders.AUTHORIZATION, bearer("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurements[0].value").isNumber());

        for (String url : new String[]{"/actuator/metrics", "/actuator/metrics/jvm.memory.used"}) {
            mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                    .andExpect(status().isForbidden());
            mvc.perform(get(url).accept(MediaType.APPLICATION_JSON))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void autresPointsDAccesDeLActuator_nonExposes_memePourLAdministrateur() throws Exception {
        for (String url : new String[]{"/actuator/env", "/actuator/beans", "/actuator/configprops",
                "/actuator/loggers", "/actuator/heapdump"}) {
            mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer("alice")))
                    .andExpect(status().isNotFound());
        }
    }
}
