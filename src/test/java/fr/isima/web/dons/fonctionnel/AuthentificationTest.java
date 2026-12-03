package fr.isima.web.dons.fonctionnel;

import com.jayway.jsonpath.JsonPath;
import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.FabriqueDonnees;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Authentification sans état : POST/DELETE /jetons, Bearer, cookie, Basic, révocation. */
class AuthentificationTest extends TestFonctionnelBase {

    /** Ressource protégée (espace personnel). */
    private static final String PROTEGEE = "/moi";

    @Autowired
    private EntityManager em;

    @BeforeEach
    void preparer() {
        fabrique.utilisateur("marie");
    }

    private static String identifiants(String motDePasse) {
        return "{\"pseudo\":\"marie\",\"motDePasse\":\"" + motDePasse + "\"}";
    }

    @Test
    void postJetons_jsonValide_201JetonEtCookieSecurise() throws Exception {
        MvcResult resultat = mvc.perform(post("/jetons").contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON).content(identifiants(FabriqueDonnees.MOT_DE_PASSE)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.jeton").isNotEmpty())
                .andExpect(jsonPath("$.expireLe").isNotEmpty())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        startsWith("jeton="), containsString("HttpOnly"), containsString("SameSite=Strict"),
                        containsString("Path=/"), containsString("Max-Age=3600"))))
                .andReturn();

        String jeton = JsonPath.read(resultat.getResponse().getContentAsString(), "$.jeton");
        assertThat(serviceJeton.verifier(jeton)).contains("marie");
        assertThat(resultat.getRequest().getSession(false)).isNull();
    }

    @Test
    void postJetons_pseudoEnMajuscules_normalise() throws Exception {
        mvc.perform(post("/jetons").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pseudo\":\" Marie \",\"motDePasse\":\"motdepasse\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void postJetons_motDePasseFaux_401ProblemeEtDefiBearer() throws Exception {
        mvc.perform(post("/jetons").contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON).content(identifiants("mauvais")))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Identifiants invalides"));
    }

    @Test
    void postJetons_compteInconnu_401() throws Exception {
        mvc.perform(post("/jetons").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pseudo\":\"inconnu\",\"motDePasse\":\"motdepasse\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void postJetons_champsManquants_400() throws Exception {
        mvc.perform(post("/jetons").contentType(MediaType.APPLICATION_JSON).content("{\"pseudo\":\"marie\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void postJetons_formulaireNavigateur_303VersMoiAvecCookie() throws Exception {
        mvc.perform(post("/jetons").with(Csrf.jeton()).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("pseudo", "marie").param("motDePasse", FabriqueDonnees.MOT_DE_PASSE))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/moi"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, startsWith("jeton=")));
    }

    /**
     * Le jeton CSRF est renouvelé à la connexion et à la déconnexion (cookie expiré), et
     * seulement là : une requête authentifiée ordinaire ne le touche pas.
     */
    @Test
    void jetonCsrf_renouveleALaConnexionEtALaDeconnexion_pasAChaqueRequete() throws Exception {
        MvcResult connexion = mvc.perform(post("/jetons").with(Csrf.jeton()).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("pseudo", "marie").param("motDePasse", FabriqueDonnees.MOT_DE_PASSE))
                .andExpect(status().isSeeOther()).andReturn();
        assertThat(connexion.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .anySatisfy(c -> assertThat(c).startsWith(Csrf.COOKIE + "=;").contains("Max-Age=0"));

        Cookie jeton = new Cookie("jeton", jetonPour("marie"));
        Cookie xsrf = new Cookie(Csrf.COOKIE, "jeton-csrf-courant");
        for (String url : new String[]{PROTEGEE, "/annonces", "/css/style.css"}) {
            MvcResult lecture = mvc.perform(get(url).accept(MediaType.TEXT_HTML).cookie(jeton, xsrf)).andReturn();
            assertThat(lecture.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                    .as(url).noneSatisfy(c -> assertThat(c).startsWith(Csrf.COOKIE + "="));
        }

        MvcResult deconnexion = mvc.perform(delete("/jetons").header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNoContent()).andReturn();
        assertThat(deconnexion.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .anySatisfy(c -> assertThat(c).startsWith(Csrf.COOKIE + "=;").contains("Max-Age=0"));
    }

    @Test
    void postJetons_formulaireAvecRetourLocal_redirigeVersRetour() throws Exception {
        mvc.perform(post("/jetons").with(Csrf.jeton()).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("pseudo", "marie").param("motDePasse", FabriqueDonnees.MOT_DE_PASSE)
                        .param("retour", "/annonces?texte=v%C3%A9lo&page=2"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/annonces?texte=v%C3%A9lo&page=2"));
    }

    @Test
    void postJetons_formulaireRetourExterne_ignore() throws Exception {
        mvc.perform(post("/jetons").with(Csrf.jeton()).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("pseudo", "marie").param("motDePasse", FabriqueDonnees.MOT_DE_PASSE)
                        .param("retour", "//site-malveillant.example/piege"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/moi"));
    }

    @Test
    void postJetons_formulaireIdentifiantsFaux_303VersConnexionSansCookie() throws Exception {
        mvc.perform(post("/jetons").with(Csrf.jeton()).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("pseudo", "marie").param("motDePasse", "mauvais")
                        .param("retour", "/annonces?a=1&b=2"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        "http://localhost/connexion?erreur=identifiants&retour=%2Fannonces%3Fa%3D1%26b%3D2"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    void postJetons_formulaireSansJetonCsrf_403() throws Exception {
        mvc.perform(post("/jetons").accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("pseudo", "marie").param("motDePasse", FabriqueDonnees.MOT_DE_PASSE))
                .andExpect(status().isForbidden());
    }

    @Test
    void bearer_valide_accesAutorise() throws Exception {
        mvc.perform(get(PROTEGEE).accept(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk());
    }

    @Test
    void bearer_invalide_401InvalidTokenMemeSurRessourcePublique() throws Exception {
        mvc.perform(get("/utilisateurs/marie").accept(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer abc.def"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("error=\"invalid_token\"")))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void anonyme_clientApi_401Probleme() throws Exception {
        mvc.perform(get(PROTEGEE).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer realm=\"plateforme-dons\""))
                .andExpect(jsonPath("$.type").value("http://localhost/documentation/erreurs/authentification-requise"))
                .andExpect(jsonPath("$.instance").value(PROTEGEE));
    }

    @Test
    void anonyme_navigateur_303VersConnexionAvecRetour() throws Exception {
        mvc.perform(get("/moi/favoris").queryParam("page", "2").accept(MediaType.TEXT_HTML))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        "http://localhost/connexion?retour=%2Fmoi%2Ffavoris%3Fpage%3D2"));
    }

    @Test
    void cookie_valide_accesAutorise() throws Exception {
        mvc.perform(get(PROTEGEE).accept(MediaType.APPLICATION_JSON).cookie(new Cookie("jeton", jetonPour("marie"))))
                .andExpect(status().isOk());
    }

    @Test
    void cookie_invalide_requeteAnonymeEtCookiePurge() throws Exception {
        mvc.perform(get("/utilisateurs/marie").accept(MediaType.APPLICATION_JSON)
                        .cookie(new Cookie("jeton", "perime.ou-falsifie")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(startsWith("jeton=;"), containsString("Max-Age=0"))));
    }

    @Test
    void changementDeMotDePasse_jetonsAnterieursRevoques() throws Exception {
        String ancien = jetonPour("marie");
        Utilisateur marie = depotUtilisateur.findByPseudo("marie").orElseThrow();
        marie.changerMotDePasse(FabriqueDonnees.EMPREINTE_MOT_DE_PASSE);
        em.flush();

        mvc.perform(get(PROTEGEE).accept(MediaType.APPLICATION_JSON).header(HttpHeaders.AUTHORIZATION, "Bearer " + ancien))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(PROTEGEE).accept(MediaType.APPLICATION_JSON).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk());
    }

    @Test
    void basic_identifiantsValides_accesAutorise() throws Exception {
        mvc.perform(get(PROTEGEE).accept(MediaType.APPLICATION_JSON).with(httpBasic("marie", FabriqueDonnees.MOT_DE_PASSE)))
                .andExpect(status().isOk());
    }

    @Test
    void basic_identifiantsFaux_401SansDefiBasic() throws Exception {
        mvc.perform(get(PROTEGEE).accept(MediaType.APPLICATION_JSON).with(httpBasic("marie", "mauvais")))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, not(containsString("Basic"))));
    }

    @Test
    void deleteJetons_api_204EtCookieExpire() throws Exception {
        mvc.perform(delete("/jetons").header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(startsWith("jeton=;"), containsString("Max-Age=0"))));
    }

    @Test
    void deleteJetons_formulaireAvecMethodeDissimulee_303VersAccueil() throws Exception {
        mvc.perform(post("/jetons").with(Csrf.jeton()).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("_method", "DELETE")
                        .cookie(new Cookie("jeton", jetonPour("marie"))))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/?message=deconnexion"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
    }

    @Test
    void aucuneReponse_neCreeDeSession() throws Exception {
        MvcResult connexion = mvc.perform(post("/jetons").contentType(MediaType.APPLICATION_JSON)
                .content(identifiants(FabriqueDonnees.MOT_DE_PASSE))).andReturn();
        MvcResult acces = mvc.perform(get(PROTEGEE).accept(MediaType.TEXT_HTML)).andReturn();

        for (MvcResult resultat : new MvcResult[]{connexion, acces}) {
            assertThat(resultat.getRequest().getSession(false)).isNull();
            assertThat(resultat.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                    .noneMatch(c -> c.startsWith("JSESSIONID"));
        }
    }
}
