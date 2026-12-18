package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Conversation;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.Lot;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Autorisations, vérifiées dans les services : anonyme ⇒ 401 sur les écritures ;
 * non-propriétaire ⇒ 403 ; brouillon, recherche ou conversation d'autrui ⇒ 404.
 */
class AutorisationsTest extends TestFonctionnelBase {

    private static final String JSON = "{}";

    @Autowired
    private EntityManager em;

    private Annonce publiee;
    private Annonce brouillon;
    private Lot lot;
    private Long recherche;
    private Long conversation;

    @BeforeEach
    void preparer() {
        Utilisateur marie = fabrique.utilisateur("marie");
        Utilisateur lucie = fabrique.utilisateur("lucie");
        fabrique.utilisateur("karim");
        publiee = fabrique.annonce(marie).titre("Vélo de ville").enregistrer();
        brouillon = fabrique.annonce(marie).titre("Brouillon de Marie").statut(StatutAnnonce.BROUILLON).enregistrer();
        lot = fabrique.lot(marie, "Lot de Marie");
        recherche = fabrique.recherche(lucie, "Vélos", new CritereRecherche()).getId();
        Conversation c = Conversation.surAnnonce(publiee, lucie);
        em.persist(c);
        conversation = c.getId();
        fabrique.synchroniser();
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder requete) {
        return requete.contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.IF_MATCH, "*").content(JSON);
    }

    @Test
    void anonyme_ecrituresEtEspacePersonnel_401() throws Exception {
        MockHttpServletRequestBuilder[] requetes = {
                json(post("/annonces")),
                json(put("/annonces/" + publiee.getId())),
                json(patch("/annonces/" + publiee.getId())),
                delete("/annonces/" + publiee.getId()).accept(MediaType.APPLICATION_JSON),
                json(post("/lots")),
                put("/moi/favoris/" + publiee.getId()).accept(MediaType.APPLICATION_JSON),
                get("/moi").accept(MediaType.APPLICATION_JSON),
                get("/moi/recherches").accept(MediaType.APPLICATION_JSON),
                json(post("/moi/recherches")),
                get("/moi/notifications").accept(MediaType.APPLICATION_JSON),
                get("/conversations").accept(MediaType.APPLICATION_JSON),
                json(post("/conversations")),
        };
        for (MockHttpServletRequestBuilder requete : requetes) {
            mvc.perform(requete)
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, org.hamcrest.Matchers.startsWith("Bearer")));
        }
    }

    /**
     * Refus par défaut conservé : une URL qu'un contrôleur traite exige toujours d'être
     * connecté (y compris pour une méthode qu'il refuserait), mais une URL qu'aucun ne traite
     * est introuvable pour tous, plutôt qu'une invitation à se connecter suivie d'un 404.
     */
    @Test
    void anonyme_urlInconnue_404_urlExistante_toujoursAuthentification() throws Exception {
        mvc.perform(get("/nimporte-quoi").accept(MediaType.TEXT_HTML)).andExpect(status().isNotFound());
        mvc.perform(get("/moi/inexistant").accept(MediaType.APPLICATION_JSON)).andExpect(status().isNotFound());
        mvc.perform(json(post("/annonces/" + publiee.getId() + "/inexistant"))).andExpect(status().isNotFound());

        mvc.perform(get("/moi").accept(MediaType.TEXT_HTML))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, containsString("/connexion")));
        mvc.perform(get("/moi").accept(MediaType.APPLICATION_JSON)).andExpect(status().isUnauthorized());
        // Méthode que le contrôleur refuserait : l'URL existe.
        mvc.perform(post("/moi/favoris/" + publiee.getId()).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
        // Point d'accès de supervision (hors des contrôleurs de l'application).
        mvc.perform(get("/actuator").accept(MediaType.APPLICATION_JSON)).andExpect(status().isUnauthorized());

        mvc.perform(get("/nimporte-quoi").accept(MediaType.TEXT_HTML).header(HttpHeaders.AUTHORIZATION, bearer("karim")))
                .andExpect(status().isNotFound());
    }

    @Test
    void anonyme_lecturesPubliques_autorisees() throws Exception {
        for (String url : new String[]{"/", "/annonces", "/annonces/" + publiee.getId(), "/lots", "/lots/" + lot.getId(),
                "/utilisateurs/marie", "/mots-cles", "/zones"}) {
            mvc.perform(get(url).accept(MediaType.APPLICATION_JSON)).andExpect(status().isOk());
        }
    }

    /**
     * {@code OPTIONS} décrit les méthodes d'une ressource ({@code Allow}) sans rien exécuter ni
     * exposer : il est public, y compris sur une ressource protégée.
     */
    @Test
    void options_public_200AvecAllow() throws Exception {
        mvc.perform(options("/annonces/" + publiee.getId()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ALLOW,
                        allOf(containsString("GET"), containsString("PUT"), containsString("PATCH"), containsString("DELETE"))));
        mvc.perform(options("/moi"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ALLOW, allOf(containsString("GET"), containsString("PATCH"))));
        mvc.perform(options("/conversations/" + conversation).header(HttpHeaders.AUTHORIZATION, bearer("karim")))
                .andExpect(status().isOk());
    }

    @Test
    void anonymeNavigateur_formulaireDEcriture_redirigeVersConnexion() throws Exception {
        mvc.perform(post("/annonces").accept(MediaType.TEXT_HTML).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("titre", "Vélo"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/connexion"));
    }

    @Test
    void nonProprietaire_403() throws Exception {
        String paul = bearer("lucie");
        mvc.perform(json(put("/annonces/" + publiee.getId())).header(HttpHeaders.AUTHORIZATION, paul)
                        .content("""
                                {"titre":"Vélo de ville","description":"Cadre acier, freins à changer","etat":"NEUF",
                                 "codePostal":"63000","ville":"Clermont-Ferrand","modeRemise":"ENVOI"}
                                """))
                .andExpect(status().isForbidden());
        mvc.perform(json(patch("/annonces/" + publiee.getId())).header(HttpHeaders.AUTHORIZATION, paul)
                        .content("{\"statut\":\"RETIREE\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/annonces/" + publiee.getId()).header(HttpHeaders.AUTHORIZATION, paul)
                        .header(HttpHeaders.IF_MATCH, "*"))
                .andExpect(status().isForbidden());
        mvc.perform(json(patch("/lots/" + lot.getId())).header(HttpHeaders.AUTHORIZATION, paul)
                        .content("{\"statut\":\"RETIRE\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/lots/" + lot.getId() + "/annonces/" + publiee.getId()).header(HttpHeaders.AUTHORIZATION, paul))
                .andExpect(status().isForbidden());
        mvc.perform(get("/annonces/" + publiee.getId() + "/editer").accept(MediaType.TEXT_HTML)
                        .cookie(new jakarta.servlet.http.Cookie("jeton", jetonPour("lucie"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void brouillonDAutrui_404EnLectureCommeEnEcriture() throws Exception {
        String lucie = bearer("lucie");
        mvc.perform(get("/annonces/" + brouillon.getId()).accept(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, lucie))
                .andExpect(status().isNotFound());
        mvc.perform(get("/annonces/" + brouillon.getId()).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound());
        mvc.perform(json(patch("/annonces/" + brouillon.getId())).header(HttpHeaders.AUTHORIZATION, lucie)
                        .content("{\"statut\":\"PUBLIEE\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/annonces/" + brouillon.getId()).accept(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk());
    }

    @Test
    void conversation_nonParticipant_404() throws Exception {
        String karim = bearer("karim");
        mvc.perform(get("/conversations/" + conversation).accept(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, karim))
                .andExpect(status().isNotFound());
        mvc.perform(get("/conversations/" + conversation + "/messages").accept(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, karim))
                .andExpect(status().isNotFound());
        mvc.perform(post("/conversations/" + conversation + "/messages").header(HttpHeaders.AUTHORIZATION, karim)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"contenu\":\"Intrus\"}"))
                .andExpect(status().isNotFound());
        for (String participant : new String[]{"marie", "lucie"}) {
            mvc.perform(get("/conversations/" + conversation).accept(MediaType.APPLICATION_JSON)
                            .header(HttpHeaders.AUTHORIZATION, bearer(participant)))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void ressourcesPersonnellesDAutrui_404() throws Exception {
        mvc.perform(get("/moi/recherches/" + recherche).accept(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, bearer("karim")))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/moi/recherches/" + recherche).header(HttpHeaders.AUTHORIZATION, bearer("karim"))
                        .header(HttpHeaders.IF_MATCH, "*"))
                .andExpect(status().isNotFound());
    }

    @Test
    void rechercheSauvegardee_reserveeAuxUtilisateursEnregistres() throws Exception {
        mvc.perform(json(post("/moi/recherches")).content("{\"nom\":\"Anonyme\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/moi/recherches").header(HttpHeaders.AUTHORIZATION, bearer("karim"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"nom\":\"Mes vélos\",\"motsCles\":[\"velo\"]}"))
                .andExpect(status().isCreated());
    }
}
