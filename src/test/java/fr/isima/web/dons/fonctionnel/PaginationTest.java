package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.domaine.Utilisateur;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Pagination obligatoire et bornée ; liens de navigation qui conservent les filtres. */
class PaginationTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";

    @BeforeEach
    void preparer() {
        Utilisateur marie = fabrique.utilisateur("marie");
        for (int i = 0; i < 25; i++) {
            fabrique.annonce(marie).titre("Objet numéro " + i).zone(i % 2 == 0 ? "63000" : "69003", "Ville")
                    .motsCles("lot-test").enregistrer();
        }
        fabrique.synchroniser();
    }

    @Test
    void tailleParDefaut20_etMaximum100() throws Exception {
        mvc.perform(get("/annonces").accept(HAL))
                .andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$._embedded.annonces", hasSize(20)));
        mvc.perform(get("/annonces").queryParam("size", "5000").accept(HAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(100))
                .andExpect(jsonPath("$._embedded.annonces", hasSize(25)));
    }

    @Test
    void liensNextPrevFirstLast() throws Exception {
        mvc.perform(get("/annonces").queryParam("size", "10").accept(HAL))
                .andExpect(jsonPath("$.page.totalPages").value(3))
                .andExpect(jsonPath("$._links.prev").doesNotExist())
                .andExpect(jsonPath("$._links.next.href", containsString("page=1")))
                .andExpect(jsonPath("$._links.last.href", containsString("page=2")));
        mvc.perform(get("/annonces").queryParam("size", "10").queryParam("page", "1").accept(HAL))
                .andExpect(jsonPath("$._links.prev.href", containsString("page=0")))
                .andExpect(jsonPath("$._links.next.href", containsString("page=2")));
        mvc.perform(get("/annonces").queryParam("size", "10").queryParam("page", "2").accept(HAL))
                .andExpect(jsonPath("$._embedded.annonces", hasSize(5)))
                .andExpect(jsonPath("$._links.next").doesNotExist())
                .andExpect(jsonPath("$._links.first.href", containsString("page=0")));
    }

    @Test
    void liensConserventLesFiltresEtLeTri() throws Exception {
        mvc.perform(get("/annonces").queryParam("departement", "63").queryParam("motsCles", "lot-test")
                        .queryParam("tri", "titre").queryParam("size", "5").accept(HAL))
                .andExpect(jsonPath("$.page.totalElements").value(13))
                .andExpect(jsonPath("$._links.next.href", allOf(containsString("departement=63"),
                        containsString("motsCles=lot-test"), containsString("tri=titre"), containsString("size=5"),
                        containsString("page=1"))));
    }

    @Test
    void pageAuDelaDeLaDerniere_videMaisValide() throws Exception {
        mvc.perform(get("/annonces").queryParam("page", "99").accept(HAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.annonces").isEmpty())
                .andExpect(jsonPath("$._links.prev.href", containsString("page=98")));
    }
}
