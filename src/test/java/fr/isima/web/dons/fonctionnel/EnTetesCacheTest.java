package fr.isima.web.dons.fonctionnel;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Politiques de cache par type de ressource et {@code Vary} sur toutes les réponses négociées. */
class EnTetesCacheTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";

    private String annonce;

    @BeforeEach
    void preparer() {
        annonce = "/annonces/" + fabrique.annonce(fabrique.utilisateur("marie")).enregistrer().getId();
        fabrique.synchroniser();
    }

    @Test
    void ressourcesPubliques_anonyme_publicMaxAgeCourt() throws Exception {
        for (String url : new String[]{"/annonces", annonce, annonce + "/mots-cles", "/utilisateurs/marie"}) {
            mvc.perform(get(url).accept(HAL))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL,
                            allOf(containsString("public"), containsString("max-age=30"), containsString("must-revalidate"))));
        }
    }

    @Test
    void representationPersonnalisee_privee() throws Exception {
        mvc.perform(get("/annonces").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL,
                        allOf(containsString("private"), containsString("no-cache"), not(containsString("public")))));
    }

    @Test
    void espacePersonnel_jamaisEnCachePartage() throws Exception {
        for (String url : new String[]{"/moi", "/moi/favoris", "/moi/recherches", "/moi/notifications", "/conversations"}) {
            mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL,
                            allOf(containsString("private"), containsString("no-cache"), not(containsString("public")))));
        }
    }

    @Test
    void referentiels_publicLong_documentation_tresLong() throws Exception {
        for (String url : new String[]{"/mots-cles", "/zones"}) {
            mvc.perform(get(url).accept(HAL))
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, allOf(containsString("public"), containsString("max-age=3600"))));
        }
        mvc.perform(get("/documentation/annonces").accept(MediaType.TEXT_HTML))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, allOf(containsString("max-age=86400"), containsString("immutable"))));
        mvc.perform(get("/lots").accept(HAL))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, allOf(containsString("public"), containsString("max-age=30"))));
    }

    @Test
    void varyEgalementSurLesPagesHtml() throws Exception {
        mvc.perform(get("/annonces").accept(MediaType.TEXT_HTML)).andExpect(header().stringValues(HttpHeaders.VARY,
                org.hamcrest.Matchers.hasItem("Accept, Authorization, Cookie")));
    }

    @Test
    void jetons_noStore() throws Exception {
        mvc.perform(post("/jetons").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pseudo\":\"marie\",\"motDePasse\":\"motdepasse\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
    }

    @Test
    void actuator_noStore() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
    }

    @Test
    void erreurs_nonMisesEnCache() throws Exception {
        mvc.perform(get("/moi").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
    }

    @Test
    void vary_surToutesLesReponsesNegociees() throws Exception {
        String vary = "Accept, Authorization, Cookie";
        mvc.perform(get("/annonces").accept(HAL)).andExpect(header().stringValues(HttpHeaders.VARY,
                org.hamcrest.Matchers.hasItem(vary)));
        mvc.perform(get(annonce).accept(HAL)).andExpect(header().stringValues(HttpHeaders.VARY,
                org.hamcrest.Matchers.hasItem(vary)));
        mvc.perform(get("/moi").accept(MediaType.APPLICATION_JSON)).andExpect(header().stringValues(HttpHeaders.VARY,
                org.hamcrest.Matchers.hasItem(vary)));
        mvc.perform(post("/jetons").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pseudo\":\"marie\",\"motDePasse\":\"x\"}"))
                .andExpect(header().stringValues(HttpHeaders.VARY, org.hamcrest.Matchers.hasItem(vary)));
    }
}
