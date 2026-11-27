package fr.isima.web.dons.fonctionnel;

import com.jayway.jsonpath.JsonPath;
import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Recherches sauvegardées : CRUD conditionnel, résultats = recherche interactive, HTML. */
class RechercheSauvegardeeTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";
    private static final String VELOS_63 = """
            {"nom":"Vélos 63","departement":"63","motsCles":["Vélo"],"etats":["A_REPARER","BON_ETAT"]}
            """;

    @BeforeEach
    void preparer() {
        Utilisateur marie = fabrique.utilisateur("marie");
        fabrique.utilisateur("lucie");
        fabrique.annonce(marie).titre("Vélo de ville").etat(Etat.A_REPARER).zone("63000", "Clermont-Ferrand")
                .motsCles("velo").enregistrer();
        fabrique.annonce(marie).titre("Vélo enfant").etat(Etat.BON_ETAT).zone("69003", "Lyon")
                .motsCles("velo").enregistrer();
        fabrique.annonce(marie).titre("Table basse").zone("63000", "Clermont-Ferrand").motsCles("meuble").enregistrer();
        fabrique.synchroniser();
    }

    private String creer(String corps) throws Exception {
        return mvc.perform(post("/moi/recherches").header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL).content(corps))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION).replace("http://localhost", "");
    }

    @Test
    void creer_criteresNormalisesEtLiens() throws Exception {
        String url = creer(VELOS_63);

        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nom").value("Vélos 63"))
                .andExpect(jsonPath("$.motsCles[0]").value("velo"))
                .andExpect(jsonPath("$.etats", containsInAnyOrder("A_REPARER", "BON_ETAT")))
                .andExpect(jsonPath("$.notificationsActivees").value(true))
                .andExpect(jsonPath("$._links.resultats.href").value("http://localhost" + url + "/resultats"))
                .andExpect(jsonPath("$._links.annonces.href", allOf(containsString("/annonces?"),
                        containsString("departement=63"), containsString("motsCles=velo"))))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")));
    }

    @Test
    void resultats_memeCollectionQueLaRechercheInteractive() throws Exception {
        String url = creer(VELOS_63);

        String location = mvc.perform(get(url + "/resultats").header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(status().isSeeOther())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);

        List<String> viaRecherche = JsonPath.read(mvc.perform(get(location.replace("http://localhost", "")).accept(HAL))
                .andReturn().getResponse().getContentAsString(), "$._embedded.annonces[*].titre");
        List<String> interactive = JsonPath.read(mvc.perform(get("/annonces").accept(HAL)
                        .queryParam("departement", "63").queryParam("motsCles", "velo")
                        .queryParam("etats", "A_REPARER", "BON_ETAT"))
                .andReturn().getResponse().getContentAsString(), "$._embedded.annonces[*].titre");
        assertThat(viaRecherche).containsExactly("Vélo de ville").isEqualTo(interactive);
    }

    @Test
    void creer_nomDejaUtilise_409() throws Exception {
        creer(VELOS_63);
        mvc.perform(post("/moi/recherches").header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .contentType(MediaType.APPLICATION_JSON).content(VELOS_63))
                .andExpect(status().isConflict());
    }

    @Test
    void patch_desactiverLesNotifications_conditionnel() throws Exception {
        String url = creer(VELOS_63);
        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"notificationsActivees\":false}"))
                .andExpect(status().isPreconditionRequired());

        String etag = etag(url, "lucie");
        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("lucie")).header(HttpHeaders.IF_MATCH, etag)
                        .contentType("application/merge-patch+json").accept(HAL).content("{\"notificationsActivees\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notificationsActivees").value(false))
                .andExpect(jsonPath("$.departement").value("63"));
    }

    @Test
    void patch_critereSeul_versionEtEtagChangent() throws Exception {
        String url = creer(VELOS_63);
        String etag = etag(url, "lucie");

        String nouveau = mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .header(HttpHeaders.IF_MATCH, etag).contentType(MediaType.APPLICATION_JSON).accept(HAL)
                        .content("{\"etats\":[\"NEUF\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etats", containsInAnyOrder("NEUF")))
                .andExpect(jsonPath("$.motsCles[0]").value("velo"))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(nouveau).isNotEqualTo(etag);
    }

    @Test
    void put_remplacementComplet() throws Exception {
        String url = creer(VELOS_63);
        mvc.perform(put(url).header(HttpHeaders.AUTHORIZATION, bearer("lucie")).header(HttpHeaders.IF_MATCH, etag(url, "lucie"))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL)
                        .content("{\"nom\":\"Meubles\",\"motsCles\":[\"meuble\"],\"notificationsActivees\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nom").value("Meubles"))
                .andExpect(jsonPath("$.departement").doesNotExist())
                .andExpect(jsonPath("$.notificationsActivees").value(false));
    }

    @Test
    void supprimer_conditionnel() throws Exception {
        String url = creer(VELOS_63);
        mvc.perform(delete(url).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(delete(url).header(HttpHeaders.AUTHORIZATION, bearer("lucie")).header(HttpHeaders.IF_MATCH, etag(url, "lucie")))
                .andExpect(status().isNoContent());
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(status().isNotFound());
    }

    @Test
    void rechercheDAutrui_introuvable() throws Exception {
        String url = creer(VELOS_63);
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNotFound());
        mvc.perform(get(url + "/resultats").header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNotFound());
    }

    @Test
    void liste_etLienDepuisMoi() throws Exception {
        creer(VELOS_63);
        mvc.perform(get("/moi").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$._links.mes-recherches.href").value("http://localhost/moi/recherches"));
        mvc.perform(get("/moi/recherches").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.recherches[0].nom").value("Vélos 63"));
        mvc.perform(get("/moi/recherches").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(jsonPath("$._embedded.recherches").isEmpty());
    }

    @Test
    void html_sauvegarderLaRechercheEnCoursPuisBasculerLesNotifications() throws Exception {
        Cookie cookie = new Cookie("jeton", jetonPour("lucie"));
        String page = mvc.perform(get("/annonces").queryParam("departement", "63").queryParam("motsCles", "velo")
                        .accept(MediaType.TEXT_HTML).cookie(cookie))
                .andExpect(content().string(containsString("Sauvegarder cette recherche")))
                .andReturn().getResponse().getContentAsString();
        assertThat(page).contains("/moi/recherches/nouvelle?departement=63&amp;motsCles=velo");

        mvc.perform(get("/moi/recherches/nouvelle").queryParam("departement", "63").queryParam("motsCles", "velo")
                        .accept(MediaType.TEXT_HTML).cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("value=\"63\""), containsString("value=\"velo\""))));

        mvc.perform(post("/moi/recherches").with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("nom", "Vélos du 63").param("departement", "63").param("motsCles", "velo")
                        .param("notificationsActivees", "true"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "/moi/recherches?message=recherche-enregistree"));

        String liste = mvc.perform(get("/moi/recherches").accept(MediaType.TEXT_HTML).cookie(cookie))
                .andExpect(content().string(allOf(containsString("Vélos du 63"), containsString("département 63"),
                        containsString("Désactiver les notifications"))))
                .andReturn().getResponse().getContentAsString();
        String id = liste.replaceAll("(?s).*href=\"/moi/recherches/(\\d+)\".*", "$1");
        String etag = liste.replaceAll("(?s).*name=\"_etag\" value=\"([^\"]+)\".*", "$1").replace("&quot;", "\"");

        mvc.perform(post("/moi/recherches/" + id).with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("_method", "PATCH").param("_etag", etag).param("notificationsActivees", "false"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        "/moi/recherches?message=notifications-recherche-desactivees"));
    }
}
