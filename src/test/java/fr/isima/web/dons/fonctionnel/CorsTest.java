package fr.isima.web.dons.fonctionnel;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CORS activé pour une origine ({@code app.cors.origines-autorisees}) : un client web servi
 * ailleurs peut appeler l'API avec un jeton {@code Bearer}, lire {@code ETag} et
 * {@code Location}, et envoyer {@code If-Match}. Jamais de cookie (pas de « credentials »).
 */
@TestPropertySource(properties = "app.cors.origines-autorisees=https://client.exemple")
class CorsTest extends TestFonctionnelBase {

    private static final String CLIENT = "https://client.exemple";

    private String annonce;

    @BeforeEach
    void preparer() {
        annonce = "/annonces/" + fabrique.annonce(fabrique.utilisateur("marie")).enregistrer().getId();
        fabrique.synchroniser();
    }

    @Test
    void requetePreliminaire_origineAutorisee_ecritureConditionnellePermise() throws Exception {
        mvc.perform(options(annonce).header(HttpHeaders.ORIGIN, CLIENT)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PATCH")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization, content-type, if-match"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, CLIENT))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, containsString("PATCH")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, allOf(
                        containsStringIgnoringCase("authorization"), containsStringIgnoringCase("if-match"))))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
    }

    @Test
    void lecture_origineAutorisee_validateursLisiblesParLeClient() throws Exception {
        mvc.perform(get(annonce).accept("application/hal+json").header(HttpHeaders.ORIGIN, CLIENT))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, CLIENT))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, allOf(
                        containsString("ETag"), containsString("Location"), containsString("Last-Modified"))));
    }

    @Test
    void origineNonAutorisee_403SansEnTeteCors() throws Exception {
        mvc.perform(options("/annonces").header(HttpHeaders.ORIGIN, "https://autre.exemple")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }
}
