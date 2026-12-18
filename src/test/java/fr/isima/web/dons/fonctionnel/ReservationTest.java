package fr.isima.web.dons.fonctionnel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/**
 * Réserver une annonce « pour » quelqu'un, de bout en bout (transactions réelles : la
 * notification du bénéficiaire est envoyée après validation).
 */
class ReservationTest extends TestFonctionnelSansTransaction {

    private static final String HAL = "application/hal+json";

    private String url;

    @BeforeEach
    void preparer() {
        url = enTransaction(() -> {
            Utilisateur marie = fabrique.utilisateur("marie");
            fabrique.utilisateur("lucie");
            Utilisateur karim = fabrique.utilisateur("karim");
            karim.activerNotifications(false);
            return "/annonces/" + fabrique.annonce(marie).statut(StatutAnnonce.PUBLIEE).enregistrer().getId();
        });
    }

    private org.springframework.test.web.servlet.ResultActions reserver(String corps) throws Exception {
        return mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                .header(HttpHeaders.IF_MATCH, etag(url, "marie"))
                .contentType("application/merge-patch+json").accept(HAL).content(corps));
    }

    private int notificationsDe(String pseudo, String type) throws Exception {
        String corps = mvc.perform(get("/moi/notifications").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer(pseudo)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        java.util.List<String> types = JsonPath.read(corps, "$.._embedded.notifications[*].type");
        return (int) types.stream().filter(type::equals).count();
    }

    @Test
    void reserverPourQuelquUn_annonceReserveeAuNomDuBeneficiaire() throws Exception {
        reserver("{\"statut\":\"RESERVEE\",\"reservePour\":\"lucie\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("RESERVEE"))
                .andExpect(jsonPath("$.reservePour").value("lucie"));
    }

    /**
     * Pour qui une annonce est réservée ne regarde que le donneur et le bénéficiaire : ni un
     * autre utilisateur, ni un anonyme ne l'apprennent (fiche HAL et HTML, favoris).
     */
    @Test
    void beneficiaire_visibleDuSeulDonneurEtDuBeneficiaire() throws Exception {
        reserver("{\"statut\":\"RESERVEE\",\"reservePour\":\"lucie\"}").andExpect(status().isOk());

        for (String partie : new String[]{"marie", "lucie"}) {
            mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer(partie)))
                    .andExpect(jsonPath("$.reservePour").value("lucie"));
        }
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("karim")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("RESERVEE"))
                .andExpect(jsonPath("$.reservePour").doesNotExist());
        mvc.perform(get(url).accept(HAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservePour").doesNotExist());

        mvc.perform(get(url).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("pour lucie"))));
        mvc.perform(get(url).accept(MediaType.TEXT_HTML).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(content().string(containsString("Réservée pour lucie")));

        String annonceId = url.substring(url.lastIndexOf('/') + 1);
        mvc.perform(put("/moi/favoris/" + annonceId).header(HttpHeaders.AUTHORIZATION, bearer("karim")))
                .andExpect(status().isNoContent());
        mvc.perform(get("/moi/favoris").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("karim")))
                .andExpect(jsonPath("$._embedded.favoris[0].annonce.statut").value("RESERVEE"))
                .andExpect(jsonPath("$._embedded.favoris[0].annonce.reservePour").doesNotExist());
    }

    @Test
    void beneficiaire_estNotifieApresValidation() throws Exception {
        reserver("{\"statut\":\"RESERVEE\",\"reservePour\":\"lucie\"}").andExpect(status().isOk());

        mvc.perform(get("/moi/notifications").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$._embedded.notifications", hasSize(1)))
                .andExpect(jsonPath("$._embedded.notifications[0].type").value("ANNONCE_RESERVEE"))
                .andExpect(jsonPath("$._embedded.notifications[0].annonceId").exists())
                .andExpect(jsonPath("$._embedded.notifications[0].lue").value(false));
        assertThat(notificationsDe("marie", "ANNONCE_RESERVEE")).as("le donneur n'est pas notifié").isZero();
    }

    @Test
    void beneficiaireSansNotifications_reservationFaiteSansNotification() throws Exception {
        reserver("{\"statut\":\"RESERVEE\",\"reservePour\":\"karim\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservePour").value("karim"));

        assertThat(notificationsDe("karim", "ANNONCE_RESERVEE")).isZero();
    }

    @Test
    void reserverPourSoiMeme_422() throws Exception {
        reserver("{\"statut\":\"RESERVEE\",\"reservePour\":\"marie\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void beneficiaireInconnu_404() throws Exception {
        reserver("{\"statut\":\"RESERVEE\",\"reservePour\":\"fantome\"}").andExpect(status().isNotFound());
    }

    @Test
    void reservePourSansStatutReservee_422() throws Exception {
        reserver("{\"reservePour\":\"lucie\"}").andExpect(status().isUnprocessableEntity());
        reserver("{\"statut\":\"PUBLIEE\",\"reservePour\":\"lucie\"}").andExpect(status().isUnprocessableEntity());
    }

    @Test
    void retourALaPublication_leBeneficiaireDisparait() throws Exception {
        reserver("{\"statut\":\"RESERVEE\",\"reservePour\":\"lucie\"}").andExpect(status().isOk());

        reserver("{\"statut\":\"PUBLIEE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("PUBLIEE"))
                .andExpect(jsonPath("$.reservePour").doesNotExist());
    }

    @Test
    void autrePersonne_nePeutPasReserver_403() throws Exception {
        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("lucie")).header(HttpHeaders.IF_MATCH, "*")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"statut\":\"RESERVEE\",\"reservePour\":\"lucie\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void hypermedia_leFormulaireDeModificationAnnonceReservePour() throws Exception {
        mvc.perform(get(url).accept("application/prs.hal-forms+json").header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("reservePour")));
    }

    @Test
    void formulaireHtml_reserverPourDepuisLaPageDeLAnnonce() throws Exception {
        mvc.perform(get(url).accept(MediaType.TEXT_HTML).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"reservePour\"")));

        mvc.perform(post(url).with(Csrf.jeton()).accept(MediaType.TEXT_HTML)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("_method", "PATCH").param("_etag", etag(url, "marie"))
                        .param("statut", "RESERVEE").param("reservePour", "lucie"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, containsString(url)));

        assertThat(notificationsDe("lucie", "ANNONCE_RESERVEE")).isEqualTo(1);
    }
}
