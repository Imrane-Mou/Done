package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code /moi} : alias de l'utilisateur courant, profil complet, modification conditionnelle. */
class EspacePersonnelTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";

    @BeforeEach
    void preparer() {
        fabrique.utilisateur("marie");
    }

    @Test
    void moi_profilCompletEtLiensDeLEspacePersonnel() throws Exception {
        mvc.perform(get("/moi").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pseudo").value("marie"))
                .andExpect(jsonPath("$.email").value("marie@exemple.fr"))
                .andExpect(jsonPath("$.notificationsActivees").value(true))
                .andExpect(jsonPath("$._links.self.href").value("http://localhost/moi"))
                .andExpect(jsonPath("$._links.canonical.href").value("http://localhost/utilisateurs/marie"))
                .andExpect(jsonPath("$._links.mes-annonces.href").value("http://localhost/annonces?donneur=moi"))
                .andExpect(jsonPath("$._links.mes-lots.href").value("http://localhost/lots?donneur=moi"))
                .andExpect(jsonPath("$._links.mes-favoris.href").value("http://localhost/moi/favoris"));
    }

    @Test
    void moi_anonyme_401OuConnexion() throws Exception {
        mvc.perform(get("/moi").accept(HAL)).andExpect(status().isUnauthorized());
        mvc.perform(get("/moi").accept(MediaType.TEXT_HTML))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/connexion?retour=%2Fmoi"));
    }

    @Test
    void patch_conditionnel_profilZoneEtNotifications() throws Exception {
        mvc.perform(patch("/moi").header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"notificationsActivees\":false}"))
                .andExpect(status().isPreconditionRequired());

        String etag = etag("/moi", "marie");
        String nouveau = mvc.perform(patch("/moi").header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .header(HttpHeaders.IF_MATCH, etag).accept(HAL)
                        .contentType("application/merge-patch+json")
                        .content("{\"nomAffichage\":\"Marie D.\",\"notificationsActivees\":false,\"codePostal\":\"63000\",\"ville\":\"Clermont-Ferrand\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nomAffichage").value("Marie D."))
                .andExpect(jsonPath("$.notificationsActivees").value(false))
                .andExpect(jsonPath("$.zoneDefaut.departement").value("63"))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);

        mvc.perform(patch("/moi").header(HttpHeaders.AUTHORIZATION, bearer("marie")).header(HttpHeaders.IF_MATCH, etag)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nomAffichage\":\"Autre\"}"))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(patch("/moi").header(HttpHeaders.AUTHORIZATION, bearer("marie")).header(HttpHeaders.IF_MATCH, nouveau)
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL).content("{\"codePostal\":\"\",\"ville\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zoneDefaut").doesNotExist())
                .andExpect(jsonPath("$.nomAffichage").value("Marie D."));
    }

    @Test
    void html_tableauDeBordEtModificationParFormulaire() throws Exception {
        Cookie cookie = new Cookie("jeton", jetonPour("marie"));
        String page = mvc.perform(get("/moi").accept(MediaType.TEXT_HTML).cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Mon profil")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")))
                .andReturn().getResponse().getContentAsString();
        String etag = page.replaceAll("(?s).*name=\"_etag\" value=\"([^\"]+)\".*", "$1").replace("&quot;", "\"");

        // Case décochée : seul le marqueur _notificationsActivees est envoyé ⇒ faux
        mvc.perform(post("/moi").with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("_method", "PATCH").param("_etag", etag)
                        .param("nomAffichage", "Marie Dupont").param("codePostal", "63200").param("ville", "Riom")
                        .param("_notificationsActivees", "on"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "/moi?message=profil-modifie"));

        Utilisateur marie = depotUtilisateur.findByPseudo("marie").orElseThrow();
        assertThat(marie.isNotificationsActivees()).isFalse();
        assertThat(marie.getZoneDefaut().getVille()).isEqualTo("Riom");
    }

    @Test
    void html_formulaireInvalide_400() throws Exception {
        Cookie cookie = new Cookie("jeton", jetonPour("marie"));
        mvc.perform(post("/moi").with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("_method", "PATCH").param("_etag", "*").param("codePostal", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("5 chiffres")));
    }
}
