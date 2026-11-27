package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Preuve directe de l'absence d'état serveur : quelle que soit la requête — page HTML
 * ou API, anonyme ou authentifiée, lecture, écriture, connexion, erreur — aucune
 * session HTTP n'est créée et aucun cookie {@code JSESSIONID} n'est émis. N'importe
 * quelle instance peut donc traiter n'importe quelle requête (pas d'affinité de session).
 */
class AbsenceEtatSessionTest extends TestFonctionnelBase {

    private Annonce annonce;

    @BeforeEach
    void preparer() {
        Utilisateur marie = fabrique.utilisateur("marie");
        fabrique.utilisateur("lucie");
        annonce = fabrique.annonce(marie).titre("Vélo de ville").enregistrer();
        fabrique.synchroniser();
    }

    private void sansEtat(MockHttpServletRequestBuilder requete) throws Exception {
        MvcResult resultat = mvc.perform(requete).andReturn();
        assertThat(resultat.getRequest().getSession(false))
                .as("session créée par %s %s (statut %d)", resultat.getRequest().getMethod(),
                        resultat.getRequest().getRequestURI(), resultat.getResponse().getStatus())
                .isNull();
        assertThat(resultat.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .noneMatch(cookie -> cookie.toUpperCase().startsWith("JSESSIONID"));
    }

    @Test
    void aucuneRequete_neCreeDeSession() throws Exception {
        Cookie lucie = new Cookie("jeton", jetonPour("lucie"));
        String bearer = bearer("lucie");
        String url = "/annonces/" + annonce.getId();
        List<MockHttpServletRequestBuilder> requetes = List.of(
                // Pages HTML anonymes, connexion, inscription
                get("/").accept(MediaType.TEXT_HTML),
                get("/annonces").accept(MediaType.TEXT_HTML),
                get(url).accept(MediaType.TEXT_HTML),
                get("/connexion").accept(MediaType.TEXT_HTML),
                get("/inscription").accept(MediaType.TEXT_HTML),
                // Pages HTML authentifiées (formulaires, donc jeton CSRF)
                get("/moi").accept(MediaType.TEXT_HTML).cookie(lucie),
                get(url).accept(MediaType.TEXT_HTML).cookie(lucie),
                get("/annonces/nouvelle").accept(MediaType.TEXT_HTML).cookie(lucie),
                // Redirection vers la connexion (pas de « requête sauvegardée » en session)
                get("/moi/favoris").accept(MediaType.TEXT_HTML),
                // API
                get("/").accept("application/hal+json"),
                get(url).accept("application/prs.hal-forms+json").header(HttpHeaders.AUTHORIZATION, bearer),
                get("/moi").accept(MediaType.APPLICATION_JSON).header(HttpHeaders.AUTHORIZATION, bearer),
                put("/moi/favoris/" + annonce.getId()).header(HttpHeaders.AUTHORIZATION, bearer),
                // Connexion et déconnexion (JSON et formulaire)
                post("/jetons").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pseudo\":\"marie\",\"motDePasse\":\"motdepasse\"}"),
                post("/jetons").with(Csrf.jeton()).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("pseudo", "marie").param("motDePasse", "motdepasse"),
                delete("/jetons").header(HttpHeaders.AUTHORIZATION, bearer),
                // Écriture par formulaire (CSRF, _method, _etag, 303)
                post("/moi/favoris/" + annonce.getId()).with(Csrf.jeton()).cookie(lucie).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("_method", "DELETE"),
                // Erreurs
                get("/annonces/999999").accept(MediaType.TEXT_HTML),
                get("/annonces/999999").accept(MediaType.APPLICATION_JSON),
                get("/moi").accept(MediaType.APPLICATION_JSON),
                post("/jetons").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pseudo\":\"marie\",\"motDePasse\":\"mauvais\"}"));
        for (MockHttpServletRequestBuilder requete : requetes) {
            sansEtat(requete);
        }
    }

    @Test
    void authentification_reconstruiteAChaqueRequeteDepuisLeJeton() throws Exception {
        // Deux requêtes indépendantes, sans rien d'autre en commun que le jeton : aucune ne dépend de l'autre.
        String jeton = bearer("lucie");
        for (int i = 0; i < 2; i++) {
            MvcResult resultat = mvc.perform(get("/moi").accept(MediaType.APPLICATION_JSON)
                    .header(HttpHeaders.AUTHORIZATION, jeton)).andReturn();
            assertThat(resultat.getResponse().getStatus()).isEqualTo(200);
            assertThat(resultat.getRequest().getSession(false)).isNull();
        }
    }
}
