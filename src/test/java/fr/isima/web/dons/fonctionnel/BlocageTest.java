package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Blocage entre membres : ressource {@code /moi/blocages/{pseudo}} (idempotente) et règle de
 * la messagerie — aucune nouvelle conversation ni aucun nouveau message entre deux membres
 * dont l'un a bloqué l'autre, dans les deux sens ; l'historique reste lisible.
 */
class BlocageTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";

    private Annonce velo;

    @BeforeEach
    void preparer() {
        Utilisateur marie = fabrique.utilisateur("marie");
        fabrique.utilisateur("paul");
        fabrique.utilisateur("lucie");
        velo = fabrique.annonce(marie).titre("Vélo de ville").enregistrer();
        fabrique.synchroniser();
    }

    @Test
    void bloquerEtDebloquer_idempotents() throws Exception {
        for (int i = 0; i < 2; i++) {
            mvc.perform(put("/moi/blocages/paul").header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                    .andExpect(status().isNoContent());
        }
        mvc.perform(get("/moi/blocages/paul").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")))
                .andExpect(jsonPath("$.pseudo").value("paul"))
                .andExpect(jsonPath("$.dateBlocage").exists())
                .andExpect(jsonPath("$._links.utilisateur.href").value("http://localhost/utilisateurs/paul"));
        mvc.perform(get("/moi/blocages").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(jsonPath("$._embedded.blocages", hasSize(1)))
                .andExpect(jsonPath("$._embedded.blocages[0].pseudo").value("paul"));
        // Le blocage est propre à celui qui l'a posé.
        mvc.perform(get("/moi/blocages/marie").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("paul")))
                .andExpect(status().isNotFound());

        for (int i = 0; i < 2; i++) {
            mvc.perform(delete("/moi/blocages/paul").header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                    .andExpect(status().isNoContent());
        }
        mvc.perform(get("/moi/blocages/paul").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNotFound());
    }

    @Test
    void seBloquer_422_membreInconnu_404_anonyme_401() throws Exception {
        mvc.perform(put("/moi/blocages/marie").header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("Vous ne pouvez pas vous bloquer vous-même"));
        mvc.perform(put("/moi/blocages/inconnu").header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNotFound());
        mvc.perform(put("/moi/blocages/paul").accept(MediaType.APPLICATION_JSON)).andExpect(status().isUnauthorized());
    }

    @Test
    void conversationExistante_plusAucunMessageDansLesDeuxSens_historiqueLisible() throws Exception {
        String conversation = ouvrir("paul", 201);
        envoyer(conversation, "paul", 201);

        mvc.perform(put("/moi/blocages/paul").header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNoContent());

        envoyer(conversation, "paul", 403);
        envoyer(conversation, "marie", 403);
        mvc.perform(get(conversation + "/messages").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("paul")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.messages", hasSize(1)));
        // Rouvrir renvoie la conversation existante : rien n'est créé.
        ouvrir("paul", 303);

        mvc.perform(delete("/moi/blocages/paul").header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNoContent());
        envoyer(conversation, "paul", 201);
    }

    @Test
    void nouvelleConversation_refuseeQuelQueSoitLAuteurDuBlocage() throws Exception {
        // Marie a bloqué Lucie.
        mvc.perform(put("/moi/blocages/lucie").header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNoContent());
        mvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"annonceId\":" + velo.getId() + "}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(containsString("bloqué")));
        // Paul a bloqué Marie : il ne peut pas non plus la contacter.
        mvc.perform(put("/moi/blocages/marie").header(HttpHeaders.AUTHORIZATION, bearer("paul")))
                .andExpect(status().isNoContent());
        mvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, bearer("paul"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"annonceId\":" + velo.getId() + "}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void html_boutonDuProfil_formulaireEtAvertissementDansLaConversation() throws Exception {
        String conversation = ouvrir("paul", 201);
        mvc.perform(get("/utilisateurs/paul").accept(MediaType.TEXT_HTML).cookie(cookie("marie")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Bloquer ce membre")));
        mvc.perform(get("/utilisateurs/marie").accept(MediaType.TEXT_HTML).cookie(cookie("marie")))
                .andExpect(content().string(not(containsString("Bloquer ce membre"))));
        mvc.perform(get("/utilisateurs/paul").accept(MediaType.TEXT_HTML))
                .andExpect(content().string(not(containsString("Bloquer ce membre"))));

        mvc.perform(post("/moi/blocages/paul").with(Csrf.jeton()).cookie(cookie("marie"))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("_method", "PUT"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        "http://localhost/utilisateurs/paul?message=membre-bloque"));

        mvc.perform(get("/utilisateurs/paul").accept(MediaType.TEXT_HTML).cookie(cookie("marie")))
                .andExpect(content().string(containsString("Débloquer ce membre")));
        mvc.perform(get("/moi/blocages").accept(MediaType.TEXT_HTML).cookie(cookie("marie")))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Membres bloqués"), containsString("Compte paul"))));
        mvc.perform(get(conversation).accept(MediaType.TEXT_HTML).cookie(cookie("paul")))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("l'un de vous a bloqué l'autre"),
                        not(containsString("Votre message")))));
    }

    // ---------------------------------------------------------------- interne

    private String ouvrir(String pseudo, int statut) throws Exception {
        return mvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, bearer(pseudo))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL)
                        .content("{\"annonceId\":" + velo.getId() + "}"))
                .andExpect(status().is(statut))
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION).replace("http://localhost", "");
    }

    private void envoyer(String conversation, String pseudo, int statut) throws Exception {
        mvc.perform(post(conversation + "/messages").header(HttpHeaders.AUTHORIZATION, bearer(pseudo))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL).content("{\"contenu\":\"Bonjour\"}"))
                .andExpect(status().is(statut));
    }

    private Cookie cookie(String pseudo) {
        return new Cookie("jeton", jetonPour(pseudo));
    }
}
