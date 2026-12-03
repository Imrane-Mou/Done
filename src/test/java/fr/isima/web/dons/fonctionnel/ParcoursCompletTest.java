package fr.isima.web.dons.fonctionnel;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Parcours complet par l'API, avec de vraies transactions : inscription → jeton →
 * recherche sauvegardée → publication par un tiers → notification reçue → recherche
 * filtrée → favori → conversation → échange de messages.
 */
class ParcoursCompletTest extends TestFonctionnelSansTransaction {

    private static final String HAL = "application/hal+json";

    private String inscrireEtSeConnecter(String pseudo) throws Exception {
        mvc.perform(post("/utilisateurs").contentType(MediaType.APPLICATION_JSON).accept(HAL).content("""
                        {"pseudo":"%s","email":"%s@exemple.fr","motDePasse":"un-mot-de-passe","nomAffichage":"%s"}
                        """.formatted(pseudo, pseudo, pseudo)))
                .andExpect(status().isCreated());
        String reponse = mvc.perform(post("/jetons").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pseudo\":\"" + pseudo + "\",\"motDePasse\":\"un-mot-de-passe\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(reponse, "$.jeton");
    }

    private static String chemin(String url) {
        return url.replace("http://localhost", "");
    }

    private MvcResult lire(String url, String jeton) throws Exception {
        return mvc.perform(get(chemin(url)).accept(HAL).header(HttpHeaders.AUTHORIZATION, jeton))
                .andExpect(status().isOk()).andReturn();
    }

    @Test
    void parcoursComplet() throws Exception {
        String lucie = inscrireEtSeConnecter("lucie");
        String marie = inscrireEtSeConnecter("marie");

        // Lucie sauvegarde une recherche (notifications actives par défaut)
        mvc.perform(post("/moi/recherches").header(HttpHeaders.AUTHORIZATION, lucie)
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL)
                        .content("{\"nom\":\"Vélos du 63\",\"departement\":\"63\",\"motsCles\":[\"velo\"]}"))
                .andExpect(status().isCreated());

        // Marie publie une annonce correspondante
        String annonce = mvc.perform(post("/annonces").header(HttpHeaders.AUTHORIZATION, marie)
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL).content("""
                                {"titre":"Vélo de ville","description":"Cadre acier, freins à changer","etat":"A_REPARER",
                                 "codePostal":"63000","ville":"Clermont-Ferrand","modeRemise":"MAIN_PROPRE",
                                 "motsCles":["vélo","sport"],"statut":"PUBLIEE"}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);

        // Lucie est notifiée et suit le lien vers l'annonce
        String notifications = lire("/moi/notifications?lue=false", lucie).getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(notifications, "$._embedded.notifications[*].type"))
                .containsExactly("NOUVELLE_ANNONCE_RECHERCHE");
        String lienAnnonce = JsonPath.read(notifications, "$._embedded.notifications[0]._links.annonce.href");
        assertThat(lienAnnonce).isEqualTo(annonce);

        // Recherche filtrée
        String resultats = lire("/annonces?departement=63&motsCles=velo&etats=A_REPARER", lucie)
                .getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(resultats, "$._embedded.annonces[*].titre")).containsExactly("Vélo de ville");

        // Mise en favori, en suivant le lien « favori » de l'annonce
        String detail = lire(lienAnnonce, lucie).getResponse().getContentAsString();
        String favori = JsonPath.read(detail, "$._links.favori.href");
        mvc.perform(put(chemin(favori)).header(HttpHeaders.AUTHORIZATION, lucie)).andExpect(status().isNoContent());
        assertThat(JsonPath.<Integer>read(lire("/moi/favoris", lucie).getResponse().getContentAsString(),
                "$.page.totalElements")).isEqualTo(1);

        // Conversation sur l'annonce et échange de messages
        String conversation = mvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, lucie)
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL)
                        .content("{\"annonceId\":" + JsonPath.read(detail, "$.id") + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        String messages = JsonPath.read(lire(conversation, lucie).getResponse().getContentAsString(), "$._links.messages.href");
        mvc.perform(post(chemin(messages)).header(HttpHeaders.AUTHORIZATION, lucie)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"contenu\":\"Bonjour, je peux passer samedi ?\"}"))
                .andExpect(status().isCreated());

        // Marie est notifiée du message et répond
        String notificationsMarie = lire("/moi/notifications?lue=false", marie).getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(notificationsMarie, "$._embedded.notifications[*].type"))
                .containsExactly("NOUVEAU_MESSAGE");
        mvc.perform(post(chemin(messages)).header(HttpHeaders.AUTHORIZATION, marie)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"contenu\":\"Oui, samedi 10 h.\"}"))
                .andExpect(status().isCreated());

        String fil = lire(conversation, lucie).getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(fil, "$._embedded.messages[*].contenu"))
                .containsExactly("Bonjour, je peux passer samedi ?", "Oui, samedi 10 h.");
        assertThat(JsonPath.<List<String>>read(lire("/moi/notifications?lue=false", lucie).getResponse()
                .getContentAsString(), "$._embedded.notifications[*].type"))
                .containsExactlyInAnyOrder("NOUVELLE_ANNONCE_RECHERCHE", "NOUVEAU_MESSAGE");
    }
}
