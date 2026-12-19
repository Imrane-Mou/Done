package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.FabriqueDonnees;
import fr.isima.web.dons.depot.DepotSignalement;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Role;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Signalements : création par un membre (annonce ou membre), unicité du signalement en
 * attente, visibilité restreinte, file de modération et décisions des administrateurs,
 * sanctions (annonce retirée, compte suspendu), interface HTML.
 */
class SignalementsTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";
    private static final String HAL_FORMS = "application/prs.hal-forms+json";

    @Autowired
    private DepotSignalement depotSignalement;

    private Annonce velo;

    @BeforeEach
    void preparer() {
        Utilisateur marie = fabrique.utilisateur("marie");
        fabrique.utilisateur("lucie");
        fabrique.utilisateur("paul");
        fabrique.utilisateur("alice").ajouterRole(Role.ADMIN);
        velo = fabrique.annonce(marie).titre("Vélo de ville").enregistrer();
        fabrique.synchroniser();
    }

    // ------------------------------------------------------------- création

    @Test
    void signalerUneAnnonce_201_puisDoublonEnAttente409_unAutreMembrePeutLaSignaler() throws Exception {
        String url = signalerAnnonce("lucie", "{\"motif\":\"ARNAQUE\",\"description\":\"Demande un paiement\"}", 201);
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.motif").value("ARNAQUE"))
                .andExpect(jsonPath("$.motifLibelle").value("Arnaque ou fraude"))
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE"))
                .andExpect(jsonPath("$.auteurPseudo").value("lucie"))
                .andExpect(jsonPath("$.annonceId").value(velo.getId()))
                .andExpect(jsonPath("$.administrateurPseudo").doesNotExist())
                .andExpect(jsonPath("$.annonceTitre").doesNotExist())
                .andExpect(jsonPath("$._links.annonce.href").value("http://localhost/annonces/" + velo.getId()))
                .andExpect(jsonPath("$._links.auteur.href").value("http://localhost/utilisateurs/lucie"));

        mvc.perform(post("/annonces/{id}/signalements", velo.getId()).contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .content("{\"motif\":\"SPAM\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.champ").value("annonce"));
        signalerAnnonce("paul", "{\"motif\":\"SPAM\"}", 201);
    }

    @Test
    void signalerUneAnnonce_reglesEtValidation() throws Exception {
        // Sa propre annonce.
        mvc.perform(post("/annonces/{id}/signalements", velo.getId()).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")).content("{\"motif\":\"SPAM\"}"))
                .andExpect(status().isUnprocessableEntity());
        // « Autre » sans précision.
        mvc.perform(post("/annonces/{id}/signalements", velo.getId()).contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .content("{\"motif\":\"AUTRE\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("Précisez")));
        // Motif absent.
        mvc.perform(post("/annonces/{id}/signalements", velo.getId()).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, bearer("lucie")).content("{}"))
                .andExpect(status().isBadRequest());
        // Brouillon d'autrui : introuvable.
        Annonce brouillon = fabrique.annonce(fabrique.utilisateur("karim")).titre("Brouillon caché")
                .statut(StatutAnnonce.BROUILLON).enregistrer();
        fabrique.synchroniser();
        mvc.perform(post("/annonces/{id}/signalements", brouillon.getId()).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, bearer("lucie")).content("{\"motif\":\"SPAM\"}"))
                .andExpect(status().isNotFound());
        // Anonyme.
        mvc.perform(post("/annonces/{id}/signalements", velo.getId()).contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON).content("{\"motif\":\"SPAM\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void signalerUnMembre_201_soiMeme422_inconnu404_doublon409() throws Exception {
        String url = signalerMembre("lucie", "paul", "{\"motif\":\"COMPORTEMENT_ABUSIF\"}", 201);
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$.utilisateurSignalePseudo").value("paul"))
                .andExpect(jsonPath("$.annonceId").doesNotExist())
                .andExpect(jsonPath("$._links.utilisateur.href").value("http://localhost/utilisateurs/paul"));
        signalerMembre("lucie", "lucie", "{\"motif\":\"SPAM\"}", 422);
        signalerMembre("lucie", "inconnu", "{\"motif\":\"SPAM\"}", 404);
        signalerMembre("lucie", "paul", "{\"motif\":\"SPAM\"}", 409);
    }

    @Test
    void visibilite_auteurEtAdministrateurs_seulement() throws Exception {
        String url = signalerAnnonce("lucie", "{\"motif\":\"SPAM\"}", 201);
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("paul")))
                .andExpect(status().isNotFound());
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNotFound());
        mvc.perform(get(url).accept(HAL_FORMS).header(HttpHeaders.AUTHORIZATION, bearer("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._templates.default.method").value("PATCH"))
                .andExpect(jsonPath("$._links.collection.href").value("http://localhost/signalements"));
    }

    // ------------------------------------------------------------ modération

    @Test
    void file_administrateursSeulement_filtrableParStatut() throws Exception {
        signalerAnnonce("lucie", "{\"motif\":\"SPAM\"}", 201);
        signalerMembre("paul", "marie", "{\"motif\":\"COMPORTEMENT_ABUSIF\"}", 201);
        mvc.perform(get("/signalements").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/signalements").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("alice")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")))
                .andExpect(jsonPath("$._embedded.signalements", hasSize(2)))
                .andExpect(jsonPath("$._embedded.signalements[0].auteurPseudo").value("lucie"));
        mvc.perform(get("/signalements").param("statut", "REJETE").accept(HAL)
                        .header(HttpHeaders.AUTHORIZATION, bearer("alice")))
                .andExpect(jsonPath("$._embedded.signalements", hasSize(0)))
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @Test
    void retenirUnSignalementDAnnonce_retireLAnnonce_decisionDefinitive() throws Exception {
        String url = signalerAnnonce("lucie", "{\"motif\":\"OBJET_INTERDIT\"}", 201);
        // Pas administrateur : 403 ; sans If-Match : 428 ; ETag périmé : 412.
        mvc.perform(decision(url, "RETENU").header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .header(HttpHeaders.IF_MATCH, "*"))
                .andExpect(status().isForbidden());
        mvc.perform(decision(url, "RETENU").header(HttpHeaders.AUTHORIZATION, bearer("alice")))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(decision(url, "RETENU").header(HttpHeaders.AUTHORIZATION, bearer("alice"))
                        .header(HttpHeaders.IF_MATCH, "\"signalement-" + id(url) + "-7-hal\""))
                .andExpect(status().isPreconditionFailed());

        String etag = etag(url, "alice");
        mvc.perform(decision(url, "RETENU").header(HttpHeaders.AUTHORIZATION, bearer("alice"))
                        .header(HttpHeaders.IF_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("RETENU"))
                .andExpect(jsonPath("$.dateTraitement").exists())
                .andExpect(jsonPath("$.administrateurPseudo").value("alice"));

        // L'annonce est retirée : plus visible des tiers.
        mvc.perform(get("/annonces/{id}", velo.getId()).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("paul")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/annonces/{id}", velo.getId()).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(jsonPath("$.statut").value("RETIREE"));
        // Même décision : sans effet ; décision contraire : 409.
        mvc.perform(decision(url, "RETENU").header(HttpHeaders.AUTHORIZATION, bearer("alice"))
                        .header(HttpHeaders.IF_MATCH, "*"))
                .andExpect(status().isOk());
        mvc.perform(decision(url, "REJETE").header(HttpHeaders.AUTHORIZATION, bearer("alice"))
                        .header(HttpHeaders.IF_MATCH, "*"))
                .andExpect(status().isConflict());
    }

    @Test
    void rejeter_sansSanction_puisNouveauSignalementPossible() throws Exception {
        String url = signalerAnnonce("lucie", "{\"motif\":\"SPAM\"}", 201);
        mvc.perform(decision(url, "REJETE").header(HttpHeaders.AUTHORIZATION, bearer("alice"))
                        .header(HttpHeaders.IF_MATCH, "*"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("REJETE"));
        mvc.perform(get("/annonces/{id}", velo.getId()).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("paul")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("PUBLIEE"));
        // Plus aucun signalement en attente de Lucie sur cette annonce : elle peut la signaler à nouveau.
        signalerAnnonce("lucie", "{\"motif\":\"ARNAQUE\"}", 201);
    }

    @Test
    void retenirUnSignalementDeMembre_suspendLeCompte() throws Exception {
        String jetonDePaul = bearer("paul");
        String ancienJetonDeMarie = bearer("marie");
        String conversation = mvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"annonceId\":" + velo.getId() + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION).replace("http://localhost", "");
        String url = signalerMembre("lucie", "marie", "{\"motif\":\"ARNAQUE\"}", 201);
        signalerMembre("paul", "marie", "{\"motif\":\"SPAM\"}", 201);

        mvc.perform(decision(url, "RETENU").header(HttpHeaders.AUTHORIZATION, bearer("alice"))
                        .header(HttpHeaders.IF_MATCH, "*"))
                .andExpect(status().isOk());

        // Compte suspendu : jetons émis révoqués, et même un jeton à jour est refusé (compte inactif) ;
        // connexion refusée avec le message générique ; plus aucun message reçu.
        mvc.perform(get("/moi").accept(HAL).header(HttpHeaders.AUTHORIZATION, ancienJetonDeMarie))
                .andExpect(status().isUnauthorized());
        assertThat(depotUtilisateur.findByPseudo("marie").orElseThrow().isActif()).isFalse();
        mvc.perform(get("/moi").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/jetons").contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                        .content("{\"pseudo\":\"marie\",\"motDePasse\":\"" + FabriqueDonnees.MOT_DE_PASSE + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Pseudo ou mot de passe incorrect."));
        mvc.perform(post(conversation + "/messages").header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                        .content("{\"contenu\":\"Toujours là ?\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(containsString("suspendu")));
        // Les autres comptes ne sont pas touchés.
        mvc.perform(get("/moi").accept(HAL).header(HttpHeaders.AUTHORIZATION, jetonDePaul))
                .andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ HTML

    @Test
    void html_formulairesDeSignalement_etPageDeModeration() throws Exception {
        mvc.perform(get("/annonces/{id}", velo.getId()).accept(MediaType.TEXT_HTML).cookie(cookie("lucie")))
                .andExpect(content().string(containsString("Signaler cette annonce")));
        mvc.perform(get("/annonces/{id}", velo.getId()).accept(MediaType.TEXT_HTML).cookie(cookie("marie")))
                .andExpect(content().string(not(containsString("Signaler cette annonce"))));
        mvc.perform(get("/annonces/{id}", velo.getId()).accept(MediaType.TEXT_HTML))
                .andExpect(content().string(not(containsString("Signaler cette annonce"))));
        mvc.perform(get("/utilisateurs/marie").accept(MediaType.TEXT_HTML).cookie(cookie("lucie")))
                .andExpect(content().string(containsString("Signaler ce membre")));

        mvc.perform(post("/annonces/{id}/signalements", velo.getId()).with(Csrf.jeton()).cookie(cookie("lucie"))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("motif", "ARNAQUE").param("description", "Demande un virement"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        "/annonces/" + velo.getId() + "?message=signalement-envoye"));

        MockHttpServletResponse page = mvc.perform(get("/signalements").param("statut", "EN_ATTENTE")
                        .accept(MediaType.TEXT_HTML).cookie(cookie("alice")))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Annonce : Vélo de ville"),
                        containsString("Demande un virement"), containsString("Retenir (sanctionner)"),
                        containsString(">Modération</a>"))))
                .andReturn().getResponse();
        String etag = page.getContentAsString().replaceAll("(?s).*name=\"_etag\" value=\"([^\"]+)\".*", "$1")
                .replace("&quot;", "\"");
        Long id = depotSignalement.findAll().getFirst().getId();
        mvc.perform(post("/signalements/{id}", id).with(Csrf.jeton()).cookie(cookie("alice"))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("_method", "PATCH").param("_etag", etag).param("statut", "REJETE"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        "/signalements?statut=EN_ATTENTE&message=signalement-traite"));

        mvc.perform(get("/signalements").accept(MediaType.TEXT_HTML).cookie(cookie("lucie")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/annonces").accept(MediaType.TEXT_HTML).cookie(cookie("lucie")))
                .andExpect(content().string(not(containsString(">Modération</a>"))));
    }

    @Test
    void hal_annonce_affordanceDeSignalementPourUnTiers() throws Exception {
        mvc.perform(get("/annonces/{id}", velo.getId()).accept(HAL_FORMS).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$._links.signalements.href")
                        .value("http://localhost/annonces/" + velo.getId() + "/signalements"))
                .andExpect(jsonPath("$._templates.signalerAnnonce.method").value("POST"));
        mvc.perform(get("/annonces/{id}", velo.getId()).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(jsonPath("$._links.signalements").doesNotExist());
    }

    // ---------------------------------------------------------------- interne

    private String signalerAnnonce(String pseudo, String corps, int statut) throws Exception {
        return mvc.perform(post("/annonces/{id}/signalements", velo.getId()).contentType(MediaType.APPLICATION_JSON)
                        .accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer(pseudo)).content(corps))
                .andExpect(status().is(statut))
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION).replace("http://localhost", "");
    }

    private String signalerMembre(String pseudo, String signale, String corps, int statut) throws Exception {
        String location = mvc.perform(post("/utilisateurs/{pseudo}/signalements", signale)
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL)
                        .header(HttpHeaders.AUTHORIZATION, bearer(pseudo)).content(corps))
                .andExpect(status().is(statut))
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        return location == null ? null : location.replace("http://localhost", "");
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder decision(
            String url, String statut) {
        return patch(url).contentType(MediaType.APPLICATION_JSON).accept(HAL)
                .content("{\"statut\":\"" + statut + "\"}");
    }

    private static String id(String url) {
        return url.substring(url.lastIndexOf('/') + 1);
    }

    private Cookie cookie(String pseudo) {
        return new Cookie("jeton", jetonPour(pseudo));
    }
}
