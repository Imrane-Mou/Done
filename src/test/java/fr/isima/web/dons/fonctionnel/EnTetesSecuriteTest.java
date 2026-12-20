package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.Csrf;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** En-têtes de sécurité des réponses ; CORS désactivé tant qu'aucune origine n'est configurée. */
class EnTetesSecuriteTest extends TestFonctionnelBase {

    /**
     * Ni script ni style en ligne dans les gabarits : la politique peut tout restreindre à la
     * même origine. Une injection de balise ne pourrait ni exécuter de script, ni poster un
     * formulaire ailleurs, ni encadrer la page.
     */
    @Test
    void pagesHtml_politiqueDeSecuriteDuContenuStricteEtReferentMemeOrigine() throws Exception {
        mvc.perform(get("/annonces").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", allOf(
                        containsString("default-src 'self'"), containsString("object-src 'none'"),
                        containsString("base-uri 'self'"), containsString("form-action 'self'"),
                        containsString("frame-ancestors 'none'"))))
                .andExpect(header().string("Referrer-Policy", "same-origin"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    /**
     * Attribut du cookie, que Tomcat écrit dans {@code Set-Cookie} (la réponse simulée de
     * MockMvc ne l'écrit que pour un {@code MockCookie}, d'où la vérification sur le cookie).
     */
    @Test
    void cookieCsrf_sameSiteExplicite() throws Exception {
        mvc.perform(get("/connexion").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(cookie().exists(Csrf.COOKIE))
                .andExpect(cookie().attribute(Csrf.COOKIE, "SameSite", "Lax"));
    }

    /** Sans origine configurée : aucun en-tête CORS, et pas de {@code Vary: Origin} inutile. */
    @Test
    void cors_desactiveParDefaut() throws Exception {
        mvc.perform(get("/annonces").accept(MediaType.APPLICATION_JSON).header(HttpHeaders.ORIGIN, "https://client.exemple"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN))
                .andExpect(header().stringValues(HttpHeaders.VARY, everyItem(not(containsString("Origin")))));
    }
}
