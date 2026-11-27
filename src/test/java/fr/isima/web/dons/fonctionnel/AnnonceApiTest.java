package fr.isima.web.dons.fonctionnel;

import com.jayway.jsonpath.JsonPath;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** CRUD de la ressource annonce de bout en bout (HAL, base H2). */
class AnnonceApiTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";
    private static final String VELO = """
            {"titre":"Vélo de ville","description":"Cadre acier, freins à changer","etat":"A_REPARER",
             "codePostal":"63000","ville":"Clermont-Ferrand","modeRemise":"MAIN_PROPRE",
             "motsCles":["Vélo","Sport"],"statut":"PUBLIEE"}
            """;

    private Utilisateur marie;

    @BeforeEach
    void preparer() {
        marie = fabrique.utilisateur("marie");
        fabrique.utilisateur("paul");
    }

    private String creerVelo() throws Exception {
        String location = mvc.perform(post("/annonces").header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL).content(VELO))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        return location.replace("http://localhost", "");
    }

    @Test
    void creerPuisConsulter_representationComplete() throws Exception {
        String url = creerVelo();

        mvc.perform(get(url).accept(HAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Vélo de ville"))
                .andExpect(jsonPath("$.statut").value("PUBLIEE"))
                .andExpect(jsonPath("$.datePublication").exists())
                .andExpect(jsonPath("$.motsCles", containsInAnyOrder("velo", "sport")))
                .andExpect(jsonPath("$.zone.departement").value("63"));
    }

    @Test
    void rechercher_filtresEtVisibilite() throws Exception {
        creerVelo();
        fabrique.annonce(marie).titre("Brouillon de marie").statut(StatutAnnonce.BROUILLON).enregistrer();

        mvc.perform(get("/annonces").accept(HAL).queryParam("motsCles", "velo").queryParam("departement", "63"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.annonces", hasSize(1)))
                .andExpect(jsonPath("$._embedded.annonces[0].titre").value("Vélo de ville"));
        mvc.perform(get("/annonces").accept(HAL).queryParam("departement", "75"))
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mvc.perform(get("/annonces").accept(HAL).queryParam("donneur", "marie"))
                .andExpect(jsonPath("$.page.totalElements").value(1));
        mvc.perform(get("/annonces").accept(HAL).queryParam("donneur", "moi")
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(jsonPath("$.page.totalElements").value(2));
    }

    @Test
    void remplacer_parLeDonneur_200NouvelleRepresentation() throws Exception {
        String url = creerVelo();

        mvc.perform(put(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .header(HttpHeaders.IF_MATCH, etag(url, "marie"))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL)
                        .content(VELO.replace("Vélo de ville", "Vélo de course").replace("63000", "69003")
                                .replace("Clermont-Ferrand", "Lyon")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Vélo de course"))
                .andExpect(jsonPath("$.zone.departement").value("69"));
    }

    @Test
    void modifierPartiellement_statut_reservee() throws Exception {
        String url = creerVelo();

        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .header(HttpHeaders.IF_MATCH, etag(url, "marie"))
                        .contentType("application/merge-patch+json").accept(HAL).content("{\"statut\":\"RESERVEE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("RESERVEE"))
                .andExpect(jsonPath("$.titre").value("Vélo de ville"));
    }

    @Test
    void modifierPartiellement_transitionInterdite_409() throws Exception {
        String url = creerVelo();
        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("marie")).header(HttpHeaders.IF_MATCH, "*")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"statut\":\"DONNEE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.depuis").value("PUBLIEE"))
                .andExpect(jsonPath("$.vers").value("DONNEE"));
    }

    @Test
    void ecritures_nonProprietaire_403() throws Exception {
        String url = creerVelo();

        mvc.perform(put(url).header(HttpHeaders.AUTHORIZATION, bearer("paul")).header(HttpHeaders.IF_MATCH, "*")
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL).content(VELO))
                .andExpect(status().isForbidden());
        mvc.perform(delete(url).header(HttpHeaders.AUTHORIZATION, bearer("paul")).header(HttpHeaders.IF_MATCH, "*"))
                .andExpect(status().isForbidden());
    }

    @Test
    void supprimer_retireLAnnonce_invisiblePourLesAutres() throws Exception {
        String url = creerVelo();

        mvc.perform(delete(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .header(HttpHeaders.IF_MATCH, etag(url, "marie")))
                .andExpect(status().isNoContent());
        mvc.perform(get(url).accept(HAL)).andExpect(status().isNotFound());
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("RETIREE"));
    }

    @Test
    void brouillonDAutrui_404PourNePasDivulguerSonExistence() throws Exception {
        Long id = fabrique.annonce(marie).titre("Brouillon secret").statut(StatutAnnonce.BROUILLON).enregistrer().getId();

        mvc.perform(get("/annonces/" + id).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("paul")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/annonces/" + id).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk());
    }

    @Test
    void motsCles_sousRessource_remplacerAjouterRetirer() throws Exception {
        String url = creerVelo();
        String motsCles = url + "/mots-cles";

        mvc.perform(get(motsCles).accept(HAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.motsCles", containsInAnyOrder("velo", "sport")))
                .andExpect(jsonPath("$._links.annonce.href").value("http://localhost" + url));

        mvc.perform(put(motsCles).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .header(HttpHeaders.IF_MATCH, etag(url, "marie"))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL).content("{\"motsCles\":[\"Ville\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.motsCles", containsInAnyOrder("ville")));

        mvc.perform(put(motsCles + "/a-reparer").header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNoContent());
        mvc.perform(put(motsCles + "/a-reparer").header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNoContent());
        mvc.perform(delete(motsCles + "/ville").header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNoContent());

        mvc.perform(get(motsCles).accept(HAL))
                .andExpect(jsonPath("$.motsCles", containsInAnyOrder("a-reparer")));
        mvc.perform(put(motsCles + "/intrus").header(HttpHeaders.AUTHORIZATION, bearer("paul")))
                .andExpect(status().isForbidden());
    }

    @Test
    void creer_onzeMotsCles_400() throws Exception {
        String trop = VELO.replace("[\"Vélo\",\"Sport\"]",
                "[\"a1\",\"a2\",\"a3\",\"a4\",\"a5\",\"a6\",\"a7\",\"a8\",\"a9\",\"a10\",\"a11\"]");
        mvc.perform(post("/annonces").header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL).content(trop))
                .andExpect(status().isBadRequest());
    }

    @Test
    void pagination_tailleAuDelaDuMaximum_plafonneeA100() throws Exception {
        String reponse = mvc.perform(get("/annonces").accept(HAL).queryParam("size", "1000"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        int taille = JsonPath.read(reponse, "$.page.size");
        org.assertj.core.api.Assertions.assertThat(taille).isEqualTo(100);
    }
}
