package fr.isima.web.dons.fonctionnel;

import com.jayway.jsonpath.JsonPath;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.web.CatalogueDocumentation;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Documentation des relations et des erreurs ; référentiels {@code /mots-cles} et {@code /zones}. */
class DocumentationEtReferentielsTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";

    @Test
    void documentationDUneRelation_htmlEtCacheTresLong() throws Exception {
        mvc.perform(get("/documentation/donneur").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Profil du donneur"), containsString("dons:donneur"))))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL,
                        allOf(containsString("max-age=86400"), containsString("immutable"), containsString("public"))));
        mvc.perform(get("/documentation").accept(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("Documentation de l'API")));
        mvc.perform(get("/documentation/inconnue").accept(MediaType.TEXT_HTML)).andExpect(status().isNotFound());
    }

    @Test
    void typeDUnProbleme_resoluVersSaDocumentation() throws Exception {
        String corps = mvc.perform(get("/annonces/999999").accept(MediaType.APPLICATION_JSON))
                .andReturn().getResponse().getContentAsString();
        String type = JsonPath.read(corps, "$.type");

        mvc.perform(get(type.replace("http://localhost", "")).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Ressource introuvable")));
        for (String code : CatalogueDocumentation.ERREURS.keySet()) {
            mvc.perform(get("/documentation/erreurs/" + code).accept(MediaType.TEXT_HTML)).andExpect(status().isOk());
        }
    }

    @Test
    void motsCles_autocompletionNormaliseeBorneeEtCacheLong() throws Exception {
        mvc.perform(get("/mots-cles").queryParam("q", "VÉ").accept(HAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.motsCles[*].libelle", everyItem(startsWith("ve"))))
                .andExpect(jsonPath("$._embedded.motsCles[0]._links.annonces.href",
                        containsString("/annonces?motsCles=ve")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL,
                        allOf(containsString("max-age=3600"), containsString("public"))));
        mvc.perform(get("/mots-cles").queryParam("limite", "3").accept(HAL))
                .andExpect(jsonPath("$._embedded.motsCles", hasSize(3)));
        mvc.perform(get("/mots-cles").queryParam("limite", "5000").accept(HAL))
                .andExpect(jsonPath("$._embedded.motsCles.length()", lessThanOrEqualTo(50)));
        mvc.perform(get("/mots-cles").queryParam("q", "zzz-inexistant").accept(HAL))
                .andExpect(jsonPath("$._embedded.motsCles").isEmpty());
    }

    @Test
    void zones_distinctesVisiblesAvecComptes() throws Exception {
        Utilisateur marie = fabrique.utilisateur("marie");
        fabrique.annonce(marie).zone("63000", "Clermont-Ferrand").enregistrer();
        fabrique.annonce(marie).zone("63000", "Clermont-Ferrand").enregistrer();
        fabrique.annonce(marie).zone("69003", "Lyon").enregistrer();
        fabrique.annonce(marie).zone("75011", "Paris").statut(fr.isima.web.dons.domaine.StatutAnnonce.BROUILLON).enregistrer();
        fabrique.synchroniser();

        String corps = mvc.perform(get("/zones").accept(HAL))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("max-age=3600")))
                .andReturn().getResponse().getContentAsString();
        List<String> villes = JsonPath.read(corps, "$._embedded.zones[*].ville");
        assertThat(villes).containsExactly("Clermont-Ferrand", "Lyon");
        assertThat(JsonPath.<Integer>read(corps, "$._embedded.zones[0].nombreAnnonces")).isEqualTo(2);

        mvc.perform(get("/zones").queryParam("departement", "69").accept(HAL))
                .andExpect(jsonPath("$._embedded.zones", hasSize(1)))
                .andExpect(jsonPath("$._embedded.zones[0]._links.annonces.href", containsString("codePostal=69003")));
    }
}
