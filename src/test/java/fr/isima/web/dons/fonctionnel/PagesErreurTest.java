package fr.isima.web.dons.fonctionnel;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pages d'erreur sur un vrai serveur : le conteneur passe réellement par
 * {@code /error} (ce que MockMvc ne simule pas).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PagesErreurTest {

    @Autowired
    private TestRestTemplate client;

    private ResponseEntity<String> lire(String url, MediaType accept) {
        HttpHeaders entetes = new HttpHeaders();
        entetes.setAccept(List.of(accept));
        return client.exchange(url, HttpMethod.GET, new HttpEntity<>(entetes), String.class);
    }

    @Test
    void ressourceIntrouvable_navigateur_page404() {
        ResponseEntity<String> reponse = lire("/annonces/999999", MediaType.TEXT_HTML);

        assertThat(reponse.getStatusCode().value()).isEqualTo(404);
        assertThat(reponse.getHeaders().getContentType().isCompatibleWith(MediaType.TEXT_HTML)).isTrue();
        assertThat(reponse.getBody()).contains("Page introuvable", "Annonce introuvable", "lang=\"fr\"");
        assertThat(reponse.getHeaders().getCacheControl()).contains("no-store");
    }

    @Test
    void ressourceIntrouvable_api_probleme() {
        ResponseEntity<String> reponse = lire("/annonces/999999", MediaType.APPLICATION_JSON);

        assertThat(reponse.getStatusCode().value()).isEqualTo(404);
        assertThat(reponse.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)).isTrue();
        assertThat(reponse.getBody()).contains("\"type\":\"http://localhost:", "/documentation/erreurs/introuvable");
    }

    @Test
    void urlInconnueSousUnEspacePublic_page404() {
        ResponseEntity<String> reponse = lire("/annonces/1/page-inexistante", MediaType.TEXT_HTML);
        assertThat(reponse.getStatusCode().value()).isEqualTo(404);
        assertThat(reponse.getBody()).contains("Page introuvable");
    }

    /**
     * Hors des espaces publics, une URL qu'aucun contrôleur ne traite est aussi introuvable pour
     * un anonyme (page ou problème, par le vrai {@code /error}) ; une URL existante exige
     * toujours une authentification (refus par défaut).
     */
    @Test
    void urlInconnueHorsEspacePublic_anonyme_404() {
        ResponseEntity<String> page = lire("/page-inexistante", MediaType.TEXT_HTML);
        assertThat(page.getStatusCode().value()).isEqualTo(404);
        assertThat(page.getBody()).contains("Page introuvable");

        ResponseEntity<String> probleme = lire("/moi/page-inexistante", MediaType.APPLICATION_JSON);
        assertThat(probleme.getStatusCode().value()).isEqualTo(404);
        assertThat(probleme.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)).isTrue();

        assertThat(lire("/moi", MediaType.APPLICATION_JSON).getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void accesRefuseParLaSecurite_navigateur_page403() {
        // Requête de formulaire sans jeton CSRF avec un cookie de jeton : refus de la chaîne de sécurité.
        HttpHeaders entetes = new HttpHeaders();
        entetes.setAccept(List.of(MediaType.TEXT_HTML));
        entetes.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        entetes.add(HttpHeaders.COOKIE, "jeton=invalide");
        ResponseEntity<String> reponse = client.exchange("/jetons", HttpMethod.POST,
                new HttpEntity<>("pseudo=marie&motDePasse=x", entetes), String.class);

        assertThat(reponse.getStatusCode().value()).isEqualTo(403);
        assertThat(reponse.getBody()).contains("Accès refusé", "Jeton CSRF");
    }

    @Test
    void parametreInvalide_navigateur_pageGenerique() {
        ResponseEntity<String> reponse = lire("/annonces?tri=prix", MediaType.TEXT_HTML);
        assertThat(reponse.getStatusCode().value()).isEqualTo(400);
        assertThat(reponse.getBody()).contains("Requête invalide", "Tri inconnu");
    }
}
