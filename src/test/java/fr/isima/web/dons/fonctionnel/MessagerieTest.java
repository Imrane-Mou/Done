package fr.isima.web.dons.fonctionnel;

import com.jayway.jsonpath.JsonPath;
import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Lot;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Messagerie interne : ouverture idempotente, messages, accès des participants, notification. */
class MessagerieTest extends TestFonctionnelSansTransaction {

    private static final String HAL = "application/hal+json";

    private Long annonceId;
    private Long lotId;

    @BeforeEach
    void preparer() {
        enTransaction(() -> {
            Utilisateur marie = fabrique.utilisateur("marie");
            fabrique.utilisateur("lucie");
            fabrique.utilisateur("karim");
            Annonce velo = fabrique.annonce(marie).titre("Vélo de ville").enregistrer();
            Lot lot = fabrique.lot(marie, "Équipement de cuisine");
            fabrique.annonce(marie).titre("Robot pâtissier").lot(lot).enregistrer();
            annonceId = velo.getId();
            lotId = lot.getId();
        });
    }

    private String ouvrir(String pseudo, String corps, int statut) throws Exception {
        return mvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, bearer(pseudo))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL).content(corps))
                .andExpect(status().is(statut))
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION).replace("http://localhost", "");
    }

    private String envoyer(String url, String pseudo, String contenu) throws Exception {
        return mvc.perform(post(url + "/messages").header(HttpHeaders.AUTHORIZATION, bearer(pseudo))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL)
                        .content("{\"contenu\":\"" + contenu + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION).replace("http://localhost", "");
    }

    private List<String> typesNotifications(String pseudo) throws Exception {
        return JsonPath.read(mvc.perform(get("/moi/notifications").queryParam("lue", "false").accept(HAL)
                        .header(HttpHeaders.AUTHORIZATION, bearer(pseudo)))
                .andReturn().getResponse().getContentAsString(), "$._embedded.notifications[*].type");
    }

    @Test
    void ouvrir_puisRouvrir_201Puis303VersLaMemeConversation() throws Exception {
        String corps = "{\"annonceId\":" + annonceId + "}";
        String url = ouvrir("lucie", corps, 201);
        assertThat(url).matches("/conversations/\\d+");

        assertThat(ouvrir("lucie", corps, 303)).isEqualTo(url);
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sujet").value("Vélo de ville"))
                .andExpect(jsonPath("$.interlocuteurPseudo").value("marie"))
                .andExpect(jsonPath("$._links.annonce.href").value("http://localhost/annonces/" + annonceId))
                .andExpect(jsonPath("$._links.messages.href").value("http://localhost" + url + "/messages"));
    }

    @Test
    void echange_messagesNotificationEtAccuseDeLecture() throws Exception {
        String url = ouvrir("lucie", "{\"annonceId\":" + annonceId + "}", 201);

        String message = envoyer(url, "lucie", "Bonjour, toujours disponible ?");
        mvc.perform(get(message).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenu").value("Bonjour, toujours disponible ?"))
                .andExpect(jsonPath("$.deMoi").value(false));
        envoyer(url, "lucie", "Je peux passer samedi.");

        // Une seule notification non lue par conversation, quel que soit le nombre de messages.
        assertThat(typesNotifications("marie")).containsExactly("NOUVEAU_MESSAGE");
        mvc.perform(get("/conversations").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(jsonPath("$._embedded.conversations[0].nonLus").value(2));

        // Répondre vaut accusé de lecture.
        envoyer(url, "marie", "Oui, samedi 10 h.");
        mvc.perform(get("/conversations").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(jsonPath("$._embedded.conversations[0].nonLus").value(0));
        assertThat(typesNotifications("lucie")).containsExactly("NOUVEAU_MESSAGE");

        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$._embedded.messages", hasSize(3)))
                .andExpect(jsonPath("$._embedded.messages[2].auteurPseudo").value("marie"));
        mvc.perform(get(url + "/messages").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$._links.conversation.href").value("http://localhost" + url));
    }

    /**
     * Accusé de lecture explicite : {@code PATCH {"lu": true}} marque lus les messages reçus
     * sans répondre. Consulter le fil n'en vaut pas un ({@code GET} reste sûr).
     */
    @Test
    void patchLu_marqueLusLesMessagesRecusSansRepondre() throws Exception {
        String url = ouvrir("lucie", "{\"annonceId\":" + annonceId + "}", 201);
        envoyer(url, "lucie", "Bonjour");
        envoyer(url, "lucie", "Toujours disponible ?");

        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk());
        mvc.perform(get("/conversations").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(jsonPath("$._embedded.conversations[0].nonLus").value(2));
        mvc.perform(get(url).accept("application/prs.hal-forms+json").header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(jsonPath("$._templates.marquerLus.method").value("PATCH"))
                .andExpect(jsonPath("$._templates.marquerLus.properties[*].name", hasItem("lu")));

        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .contentType("application/merge-patch+json").content("{\"lu\":true}"))
                .andExpect(status().isNoContent());

        mvc.perform(get("/conversations").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(jsonPath("$._embedded.conversations[0].nonLus").value(0));
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$._embedded.messages", hasSize(2)))
                .andExpect(jsonPath("$._embedded.messages[*].lu", everyItem(is(true))));
    }

    /** L'auteur d'un message voit quand il a été lu (HAL et HTML) ; le destinataire n'a rien de tel sur les siens. */
    @Test
    void accuseDeLecture_dateDeLectureVisibleDeLAuteur() throws Exception {
        String url = ouvrir("lucie", "{\"annonceId\":" + annonceId + "}", 201);
        String message = envoyer(url, "lucie", "Bonjour");
        Cookie lucie = new Cookie("jeton", jetonPour("lucie"));

        mvc.perform(get(message).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$.lu").value(false))
                .andExpect(jsonPath("$.dateLecture").doesNotExist());
        mvc.perform(get(url).accept(MediaType.TEXT_HTML).cookie(lucie))
                .andExpect(content().string(not(containsString("class=\"lecture\""))));

        Instant avant = Instant.now();
        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .contentType("application/merge-patch+json").content("{\"lu\":true}"))
                .andExpect(status().isNoContent());

        String dateLecture = JsonPath.read(mvc.perform(get(message).accept(HAL)
                        .header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$.lu").value(true))
                .andReturn().getResponse().getContentAsString(), "$.dateLecture");
        assertThat(Instant.parse(dateLecture)).isBetween(avant.minusSeconds(1), Instant.now());
        mvc.perform(get(url).accept(MediaType.TEXT_HTML).cookie(lucie))
                .andExpect(content().string(containsString("lu le <time")));
        mvc.perform(get(url).accept(MediaType.TEXT_HTML).cookie(new Cookie("jeton", jetonPour("marie"))))
                .andExpect(content().string(not(containsString("class=\"lecture\""))));
    }

    /** {@code If-Match} facultatif (marquer lu n'écrase aucune donnée), mais vérifié s'il est présent. */
    @Test
    void patchLu_ifMatchPerime412_nonParticipant404_anonyme401() throws Exception {
        String url = ouvrir("lucie", "{\"annonceId\":" + annonceId + "}", 201);
        String id = url.substring(url.lastIndexOf('/') + 1);

        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .header(HttpHeaders.IF_MATCH, "\"conversation-" + id + "-99-hal\"")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"lu\":true}"))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .header(HttpHeaders.IF_MATCH, etag(url, "marie"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"lu\":true}"))
                .andExpect(status().isNoContent());
        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("karim"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"lu\":true}"))
                .andExpect(status().isNotFound());
        mvc.perform(patch(url).contentType(MediaType.APPLICATION_JSON).content("{\"lu\":true}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void html_marquerCommeLu_boutonPuis303() throws Exception {
        String url = ouvrir("lucie", "{\"annonceId\":" + annonceId + "}", 201);
        envoyer(url, "lucie", "Bonjour Marie");
        Cookie marie = new Cookie("jeton", jetonPour("marie"));

        mvc.perform(get(url).accept(MediaType.TEXT_HTML).cookie(marie))
                .andExpect(content().string(containsString("Marquer comme lu")));
        mvc.perform(post(url).with(Csrf.jeton()).cookie(marie).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("_method", "PATCH").param("lu", "true"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, url));
        mvc.perform(get(url).accept(MediaType.TEXT_HTML).cookie(marie))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Marquer comme lu"))));
    }

    @Test
    void conversationValidee_304() throws Exception {
        String url = ouvrir("lucie", "{\"annonceId\":" + annonceId + "}", 201);
        String etag = mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);

        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());
        envoyer(url, "marie", "Nouveau message");
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk());
    }

    /** Pour un tiers, la conversation est introuvable : même réponse que pour un numéro inexistant. */
    @Test
    void nonParticipant_404_anonyme_401() throws Exception {
        String url = ouvrir("lucie", "{\"annonceId\":" + annonceId + "}", 201);

        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("karim")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value(endsWith("/documentation/erreurs/introuvable")));
        mvc.perform(get("/conversations/999999").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("karim")))
                .andExpect(status().isNotFound());
        mvc.perform(post(url + "/messages").header(HttpHeaders.AUTHORIZATION, bearer("karim"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"contenu\":\"Intrus\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(get(url).accept(HAL)).andExpect(status().isUnauthorized());
        mvc.perform(get("/conversations").accept(HAL)).andExpect(status().isUnauthorized());
    }

    @Test
    void conversationSurSaPropreAnnonce_ouSansSujet_422() throws Exception {
        mvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"annonceId\":" + annonceId + "}"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"annonceId\":" + annonceId + ",\"lotId\":" + lotId + "}"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void conversationSurUnLot_etFiltres() throws Exception {
        ouvrir("lucie", "{\"annonceId\":" + annonceId + "}", 201);
        String url = ouvrir("lucie", "{\"lotId\":" + lotId + "}", 201);

        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$.sujet").value("Lot : Équipement de cuisine"))
                .andExpect(jsonPath("$._links.lot.href").value("http://localhost/lots/" + lotId));
        mvc.perform(get("/conversations").queryParam("lot", String.valueOf(lotId)).accept(HAL)
                        .header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$._embedded.conversations", hasSize(1)));
        mvc.perform(get("/conversations").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(jsonPath("$.page.totalElements").value(2));
    }

    @Test
    void hypermedia_lienEtAffordancePourContacter() throws Exception {
        mvc.perform(get("/annonces/" + annonceId).accept("application/prs.hal-forms+json")
                        .header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$._links.conversations.href")
                        .value("http://localhost/conversations?annonce=" + annonceId))
                .andExpect(jsonPath("$._templates.*.target", hasItem("http://localhost/conversations")));
        mvc.perform(get("/moi").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$._links.mes-conversations.href").value("http://localhost/conversations"));
    }

    @Test
    void html_contacterPuisEcrire() throws Exception {
        Cookie cookie = new Cookie("jeton", jetonPour("lucie"));
        mvc.perform(get("/annonces/" + annonceId).accept(MediaType.TEXT_HTML).cookie(cookie))
                .andExpect(content().string(containsString("Contacter le donneur")));

        String location = mvc.perform(post("/conversations").with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("annonceId", String.valueOf(annonceId)))
                .andExpect(status().isSeeOther())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        assertThat(location).matches("/conversations/\\d+");

        mvc.perform(post(location + "/messages").with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("contenu", "Bonjour Marie"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, location + "#dernier"));
        mvc.perform(post(location + "/messages").with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("contenu", " "))
                .andExpect(status().isBadRequest());

        mvc.perform(get(location).accept(MediaType.TEXT_HTML).cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Bonjour Marie"), containsString("Votre message"))));
        mvc.perform(get("/conversations").accept(MediaType.TEXT_HTML).cookie(new Cookie("jeton", jetonPour("marie"))))
                .andExpect(content().string(allOf(containsString("Vélo de ville"), containsString("1 non lu"))));
    }
}
