package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Avis sur les dons : seules les deux parties d'un don effectué s'évaluent, une fois
 * chacune ; les avis sont publics (avis du don, avis reçus, bilan du profil), en HAL
 * comme en HTML.
 */
class EvaluationsTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";
    private static final String HAL_FORMS = "application/prs.hal-forms+json";

    /** Canapé de Marie, donné à Lucie. */
    private Annonce canape;

    @BeforeEach
    void preparer() {
        Utilisateur marie = fabrique.utilisateur("marie");
        Utilisateur lucie = fabrique.utilisateur("lucie");
        fabrique.utilisateur("paul");
        canape = donnee(marie, lucie, "Canapé trois places");
        fabrique.synchroniser();
    }

    private Annonce donnee(Utilisateur donneur, Utilisateur beneficiaire, String titre) {
        Annonce annonce = fabrique.annonce(donneur).titre(titre).statut(StatutAnnonce.PUBLIEE).enregistrer();
        annonce.reserverPour(beneficiaire, Instant.now());
        annonce.changerStatut(StatutAnnonce.DONNEE, Instant.now());
        return annonce;
    }

    // ------------------------------------------------------------- création

    @Test
    void lesDeuxPartiesSEvaluent_201_unSecondAvisDuMemeAuteur409() throws Exception {
        String url = evaluer("lucie", canape, "{\"note\":5,\"commentaire\":\"  Très sympathique, canapé conforme.  \"}")
                .andExpect(status().isCreated())
                .andExpect(header().exists(HttpHeaders.ETAG))
                .andExpect(header().exists(HttpHeaders.LAST_MODIFIED))
                .andExpect(jsonPath("$.note").value(5))
                .andExpect(jsonPath("$.commentaire").value("Très sympathique, canapé conforme."))
                .andExpect(jsonPath("$.auteurPseudo").value("lucie"))
                .andExpect(jsonPath("$.destinatairePseudo").value("marie"))
                .andExpect(jsonPath("$.annonceId").value(canape.getId()))
                .andExpect(jsonPath("$._links.auteur.href").value("http://localhost/utilisateurs/lucie"))
                .andExpect(jsonPath("$._links.destinataire.href").value("http://localhost/utilisateurs/marie"))
                .andExpect(jsonPath("$._links.annonce.href").value("http://localhost/annonces/" + canape.getId()))
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        assertThat(url).startsWith("http://localhost/avis/");

        evaluer("lucie", canape, "{\"note\":1}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.champ").value("annonce"))
                .andExpect(jsonPath("$.detail").value(containsString("définitif")));
        evaluer("marie", canape, "{\"note\":4}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.destinatairePseudo").value("lucie"))
                .andExpect(jsonPath("$.commentaire").doesNotExist());

        // Lecture publique : un avis, puis les deux avis du don.
        String etag = mvc.perform(get(url.replace("http://localhost", "")).accept(HAL))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("public")))
                .andExpect(jsonPath("$.note").value(5))
                .andExpect(jsonPath("$._links.self.href").value(url))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        mvc.perform(get(url.replace("http://localhost", "")).accept(HAL).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());
        mvc.perform(get("/annonces/{id}/avis", canape.getId()).accept(HAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.avis", hasSize(2)))
                .andExpect(jsonPath("$._links.annonce.href").value("http://localhost/annonces/" + canape.getId()));
    }

    @Test
    void seulesLesPartiesDUnDonEffectue_peuventEvaluer() throws Exception {
        Utilisateur marie = depotUtilisateur.findByPseudo("marie").orElseThrow();
        Annonce publiee = fabrique.annonce(marie).titre("Vélo de ville").statut(StatutAnnonce.PUBLIEE).enregistrer();
        // Donnée sans bénéficiaire désigné : rien ne désigne l'autre partie.
        Annonce sansBeneficiaire = fabrique.annonce(marie).titre("Lampe").statut(StatutAnnonce.DONNEE).enregistrer();
        Annonce brouillon = fabrique.annonce(marie).titre("Brouillon").statut(StatutAnnonce.BROUILLON).enregistrer();
        fabrique.synchroniser();

        evaluer("paul", canape, "{\"note\":5}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("donneur et le bénéficiaire")));
        evaluer("marie", canape, "{\"note\":5}").andExpect(status().isCreated());
        evaluer("lucie", publiee, "{\"note\":5}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("don effectué")));
        evaluer("marie", sansBeneficiaire, "{\"note\":5}").andExpect(status().isUnprocessableEntity());
        evaluer("lucie", brouillon, "{\"note\":5}").andExpect(status().isNotFound());
        mvc.perform(post("/annonces/{id}/avis", 999_999).contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .content("{\"note\":5}"))
                .andExpect(status().isNotFound());

        // Validation : note de 1 à 5, obligatoire ; commentaire de 1000 caractères au plus.
        for (String corps : new String[]{"{\"note\":0}", "{\"note\":6}", "{}",
                "{\"note\":3,\"commentaire\":\"" + "a".repeat(1001) + "\"}"}) {
            evaluer("lucie", canape, corps).andExpect(status().isBadRequest());
        }
        // Anonyme.
        mvc.perform(post("/annonces/{id}/avis", canape.getId()).contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON).content("{\"note\":5}"))
                .andExpect(status().isUnauthorized());
        assertThat(nombreAvisDuDon(canape)).isEqualTo(1);
    }

    /** Retirer l'annonce après le don ne prive pas le bénéficiaire de son avis ; un tiers ne la voit plus. */
    @Test
    void donneeParLApiPuisRetiree_resteEvaluableParLeBeneficiaire() throws Exception {
        Utilisateur marie = depotUtilisateur.findByPseudo("marie").orElseThrow();
        Annonce velo = fabrique.annonce(marie).titre("Vélo de ville").statut(StatutAnnonce.PUBLIEE).enregistrer();
        fabrique.synchroniser();
        String url = "/annonces/" + velo.getId();

        changerStatut(url, "{\"statut\":\"RESERVEE\",\"reservePour\":\"lucie\"}");
        changerStatut(url, "{\"statut\":\"DONNEE\"}");
        mvc.perform(delete(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .header(HttpHeaders.IF_MATCH, etag(url, "marie")))
                .andExpect(status().isNoContent());

        evaluer("lucie", velo, "{\"note\":4}").andExpect(status().isCreated());
        evaluer("paul", velo, "{\"note\":1}").andExpect(status().isNotFound());
        // L'avis reste lisible, sans le titre de l'annonce retirée.
        mvc.perform(get("/utilisateurs/marie/avis").accept(HAL))
                .andExpect(jsonPath("$._embedded.avis", hasSize(1)))
                .andExpect(jsonPath("$._embedded.avis[0].annonceId").value(velo.getId()));
        mvc.perform(get("/utilisateurs/marie/avis").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Vélo de ville"))));
    }

    // -------------------------------------------------------- profil et liste

    @Test
    void profil_bilanDesAvisRecus_etListeDesAvis() throws Exception {
        Utilisateur marie = depotUtilisateur.findByPseudo("marie").orElseThrow();
        Utilisateur paul = depotUtilisateur.findByPseudo("paul").orElseThrow();
        Annonce lampe = donnee(marie, paul, "Lampe de bureau");
        fabrique.synchroniser();

        String etagAvant = mvc.perform(get("/utilisateurs/marie").accept(HAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombreAvis").value(0))
                .andExpect(jsonPath("$.noteMoyenne").doesNotExist())
                .andExpect(jsonPath("$._links.avis.href").value("http://localhost/utilisateurs/marie/avis"))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);

        String etagHtmlAvant = mvc.perform(get("/utilisateurs/marie").accept(MediaType.TEXT_HTML))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        mvc.perform(get("/utilisateurs/marie").accept(HAL).header(HttpHeaders.IF_NONE_MATCH, etagAvant))
                .andExpect(status().isNotModified());
        mvc.perform(get("/utilisateurs/marie").accept(MediaType.TEXT_HTML).header(HttpHeaders.IF_NONE_MATCH, etagHtmlAvant))
                .andExpect(status().isNotModified());

        evaluer("lucie", canape, "{\"note\":5,\"commentaire\":\"Très sympathique\"}").andExpect(status().isCreated());
        evaluer("paul", lampe, "{\"note\":4}").andExpect(status().isCreated());

        // Le profil n'a pas changé, son bilan si : les copies en cache ne sont plus valables.
        mvc.perform(get("/utilisateurs/marie").accept(MediaType.TEXT_HTML).header(HttpHeaders.IF_NONE_MATCH, etagHtmlAvant))
                .andExpect(status().isOk());
        mvc.perform(get("/utilisateurs/marie").accept(HAL).header(HttpHeaders.IF_NONE_MATCH, etagAvant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombreAvis").value(2))
                .andExpect(jsonPath("$.noteMoyenne").value(4.5));
        mvc.perform(get("/utilisateurs/marie/avis").accept(HAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.avis", hasSize(2)))
                .andExpect(jsonPath("$._embedded.avis[0].auteurPseudo").value("paul"))
                .andExpect(jsonPath("$._embedded.avis[1].auteurPseudo").value("lucie"))
                .andExpect(jsonPath("$.page.totalElements").value(2));
        mvc.perform(get("/utilisateurs/lucie/avis").accept(HAL))
                .andExpect(jsonPath("$.page.totalElements").value(0));

        mvc.perform(get("/utilisateurs/marie").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Note moyenne 4,5 sur 5 (2 avis)")))
                .andExpect(content().string(containsString("href=\"/utilisateurs/marie/avis\"")));
        mvc.perform(get("/utilisateurs/lucie").accept(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("Aucun avis pour le moment.")));
        mvc.perform(get("/utilisateurs/marie/avis").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Avis reçus par")))
                .andExpect(content().string(containsString("Note moyenne 4,5 sur 5 (2 avis)")))
                .andExpect(content().string(containsString("@lucie")))
                .andExpect(content().string(containsString("Très sympathique")))
                .andExpect(content().string(containsString("Canapé trois places")));
        mvc.perform(get("/utilisateurs/inconnu/avis").accept(HAL)).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------- HTML et HAL-FORMS

    /**
     * Séquence d'un navigateur : la page pose le cookie {@code XSRF-TOKEN}, renvoyé ensuite
     * avec chaque requête (l'ETag de la page d'un membre connecté dépend de ce jeton).
     */
    @Test
    void html_formulaireDEvaluation_auxSeulesParties_masqueApresLAvis() throws Exception {
        String page = "/annonces/" + canape.getId();
        Cookie jeton = cookie("lucie");
        MvcResult premiere = mvc.perform(get(page).accept(MediaType.TEXT_HTML).cookie(jeton))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Évaluer le donneur")))
                .andExpect(content().string(containsString("action=\"/annonces/" + canape.getId() + "/avis\"")))
                .andReturn();
        Cookie xsrf = premiere.getResponse().getCookie(Csrf.COOKIE);
        String etagAvant = premiere.getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(xsrf).isNotNull();
        // Rien n'a changé : la copie du navigateur reste valable.
        mvc.perform(get(page).accept(MediaType.TEXT_HTML).cookie(jeton, xsrf).header(HttpHeaders.IF_NONE_MATCH, etagAvant))
                .andExpect(status().isNotModified());
        mvc.perform(get(page).accept(MediaType.TEXT_HTML).cookie(cookie("marie")))
                .andExpect(content().string(containsString("Évaluer le bénéficiaire")));
        mvc.perform(get(page).accept(MediaType.TEXT_HTML).cookie(cookie("paul")))
                .andExpect(content().string(not(containsString("Évaluer le"))));
        mvc.perform(get(page).accept(MediaType.TEXT_HTML))
                .andExpect(content().string(not(containsString("Évaluer le"))));

        mvc.perform(post(page + "/avis").cookie(jeton, xsrf).param(Csrf.PARAMETRE, xsrf.getValue())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("note", "9"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(page + "/avis").cookie(jeton, xsrf).param(Csrf.PARAMETRE, xsrf.getValue())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("note", "5").param("commentaire", "Merci !"))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl(page + "?message=avis-publie"));
        mvc.perform(post(page + "/avis").cookie(jeton, xsrf).param(Csrf.PARAMETRE, xsrf.getValue())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("note", "5"))
                .andExpect(status().isConflict());

        mvc.perform(get(page).param("message", "avis-publie").accept(MediaType.TEXT_HTML).cookie(jeton, xsrf))
                .andExpect(content().string(containsString("votre avis est publié")))
                .andExpect(content().string(not(containsString("Évaluer le donneur"))));
        // L'annonce n'a pas changé, mais le formulaire a disparu : l'ancienne copie n'est plus valable.
        mvc.perform(get(page).accept(MediaType.TEXT_HTML).cookie(jeton, xsrf).header(HttpHeaders.IF_NONE_MATCH, etagAvant))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Évaluer le donneur"))));
        assertThat(nombreAvisDuDon(canape)).isEqualTo(1);
    }

    @Test
    void halForms_lienAvisSurUnDonEffectue_affordancePourLesSeulesParties() throws Exception {
        mvc.perform(get("/annonces/{id}", canape.getId()).accept(HAL_FORMS)
                        .header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$._links.avis.href")
                        .value("http://localhost/annonces/" + canape.getId() + "/avis"))
                .andExpect(jsonPath("$._templates.evaluer.method").value("POST"))
                .andExpect(jsonPath("$._templates.evaluer.target", endsWith("/annonces/" + canape.getId() + "/avis")))
                .andExpect(jsonPath("$._templates.evaluer.properties[?(@.name == 'note')].required").value(true));
        mvc.perform(get("/annonces/{id}", canape.getId()).accept(HAL_FORMS)
                        .header(HttpHeaders.AUTHORIZATION, bearer("paul")))
                .andExpect(jsonPath("$._links.avis.href").exists())
                .andExpect(jsonPath("$._templates.evaluer").doesNotExist());

        Utilisateur marie = depotUtilisateur.findByPseudo("marie").orElseThrow();
        Annonce publiee = fabrique.annonce(marie).titre("Vélo de ville").statut(StatutAnnonce.PUBLIEE).enregistrer();
        fabrique.synchroniser();
        mvc.perform(get("/annonces/{id}", publiee.getId()).accept(HAL)
                        .header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$._links.avis").doesNotExist());
    }

    // ---------------------------------------------------------------- outils

    private ResultActions evaluer(String pseudo, Annonce annonce, String corps) throws Exception {
        return mvc.perform(post("/annonces/{id}/avis", annonce.getId()).contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON).header(HttpHeaders.AUTHORIZATION, bearer(pseudo)).content(corps));
    }

    private void changerStatut(String url, String corps) throws Exception {
        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .header(HttpHeaders.IF_MATCH, etag(url, "marie"))
                        .contentType("application/merge-patch+json").accept(HAL).content(corps))
                .andExpect(status().isOk());
    }

    private int nombreAvisDuDon(Annonce annonce) throws Exception {
        String corps = mvc.perform(get("/annonces/{id}/avis", annonce.getId()).accept(HAL))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.<java.util.List<?>>read(corps, "$._embedded.avis").size();
    }

    private Cookie cookie(String pseudo) {
        return new Cookie("jeton", jetonPour(pseudo));
    }
}
