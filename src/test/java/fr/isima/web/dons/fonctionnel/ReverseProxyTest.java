package fr.isima.web.dons.fonctionnel;

import com.jayway.jsonpath.JsonPath;
import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Exposition derrière un reverse proxy servant l'application sous
 * {@code https://exemple.fr/dons/} : toutes les URL produites (liens, Location,
 * types d'erreur, cookie, ressources statiques) reflètent les en-têtes
 * {@code X-Forwarded-*}, sans aucune configuration propre au déploiement.
 */
class ReverseProxyTest extends TestFonctionnelBase {

    private static final String PUBLIC = "https://exemple.fr/dons";
    private static final String HAL = "application/hal+json";

    private Annonce annonce;

    @BeforeEach
    void preparer() {
        Utilisateur marie = fabrique.utilisateur("marie");
        annonce = fabrique.annonce(marie).titre("Vélo de ville").enregistrer();
        for (int i = 0; i < 3; i++) {
            fabrique.annonce(marie).titre("Objet " + i).enregistrer();
        }
        fabrique.synchroniser();
    }

    private static MockHttpServletRequestBuilder derriereLeProxy(MockHttpServletRequestBuilder requete) {
        return requete.header("X-Forwarded-Host", "exemple.fr")
                .header("X-Forwarded-Proto", "https")
                .header("X-Forwarded-Prefix", "/dons");
    }

    @Test
    void liensHal_absolusAvecSchemaHotePrefixe() throws Exception {
        String corps = mvc.perform(derriereLeProxy(get("/annonces/" + annonce.getId()).accept(HAL)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        Map<String, Object> liens = JsonPath.read(corps, "$._links");
        assertThat(liens).isNotEmpty();
        List<String> hrefs = JsonPath.read(corps, "$._links..href");
        assertThat(hrefs).isNotEmpty().allSatisfy(href -> assertThat(href).startsWith(PUBLIC + "/"));
        assertThat(JsonPath.<String>read(corps, "$._links.self.href")).isEqualTo(PUBLIC + "/annonces/" + annonce.getId());
        assertThat(JsonPath.<String>read(corps, "$._links.curies[0].href")).isEqualTo(PUBLIC + "/documentation/{rel}");
    }

    @Test
    void racineEtPagination_absolues() throws Exception {
        String racine = mvc.perform(derriereLeProxy(get("/").accept(HAL))).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(racine, "$._links..href")).allSatisfy(h -> assertThat(h).startsWith(PUBLIC));

        mvc.perform(derriereLeProxy(get("/annonces").queryParam("size", "2").queryParam("departement", "63").accept(HAL)))
                .andExpect(jsonPath("$._links.next.href", allOf(startsWith(PUBLIC + "/annonces?"),
                        containsString("departement=63"), containsString("page=1"))));
    }

    @Test
    void creation_locationAbsolue() throws Exception {
        mvc.perform(derriereLeProxy(post("/annonces")).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL).content("""
                                {"titre":"Table basse","description":"Table basse en chêne massif","etat":"BON_ETAT",
                                 "codePostal":"63000","ville":"Clermont-Ferrand","modeRemise":"MAIN_PROPRE"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, startsWith(PUBLIC + "/annonces/")));
    }

    @Test
    void erreur_typeEtInstanceDerriereLeProxy() throws Exception {
        mvc.perform(derriereLeProxy(get("/annonces/999999").accept(MediaType.APPLICATION_JSON)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value(PUBLIC + "/documentation/erreurs/introuvable"))
                .andExpect(jsonPath("$.instance").value("/dons/annonces/999999"));
    }

    @Test
    void navigateur_redirectionsCookieEtRessourcesStatiques() throws Exception {
        mvc.perform(derriereLeProxy(get("/moi").accept(MediaType.TEXT_HTML)))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, PUBLIC + "/connexion?retour=%2Fmoi"));

        mvc.perform(derriereLeProxy(post("/jetons")).with(Csrf.jeton()).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("pseudo", "marie").param("motDePasse", "motdepasse"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, PUBLIC + "/moi"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Path=/dons/")));

        mvc.perform(derriereLeProxy(get("/annonces").accept(MediaType.TEXT_HTML)))
                .andExpect(content().string(allOf(containsString("href=\"/dons/css/style-"),
                        containsString("href=\"/dons/annonces/" + annonce.getId() + "\""),
                        containsString("action=\"/dons/annonces\""))));
    }

    /**
     * Un client qui n'est pas un mandataire de confiance (connexion directe depuis une adresse
     * publique) ne choisit ni l'hôte, ni le schéma, ni le préfixe des liens produits : sinon,
     * des liens vers un site tiers pourraient être mis en cache et servis à tous.
     */
    @Test
    void clientDirect_enTetesDuMandataireIgnores() throws Exception {
        mvc.perform(get("/annonces/" + annonce.getId()).accept(HAL)
                        .with(requete -> {
                            requete.setRemoteAddr("203.0.113.7");
                            return requete;
                        })
                        .header("X-Forwarded-Host", "attaquant.example")
                        .header("X-Forwarded-Proto", "https")
                        .header("X-Forwarded-Prefix", "/piege")
                        .header("Forwarded", "host=attaquant.example;proto=https"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._links.self.href").value("http://localhost/annonces/" + annonce.getId()));
    }

    @Test
    void formulaire_303RelatifAuPrefixe() throws Exception {
        mvc.perform(derriereLeProxy(post("/annonces/" + annonce.getId())).with(Csrf.jeton())
                        .cookie(new Cookie("jeton", jetonPour("marie"))).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("_method", "PATCH").param("_etag", "*").param("statut", "RESERVEE"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        "/dons/annonces/" + annonce.getId() + "?message=statut-modifie"));
    }
}
