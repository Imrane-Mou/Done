package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.service.DonneesAnnonce;
import fr.isima.web.dons.service.ServiceAnnonce;
import fr.isima.web.dons.service.ServiceNotification;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Notifications des nouvelles annonces correspondantes, de bout en bout (transactions réelles). */
class NotificationTest extends TestFonctionnelSansTransaction {

    private static final String HAL = "application/hal+json";
    private static final String VELO_63 = """
            {"titre":"Vélo de ville","description":"Cadre acier, freins à changer","etat":"A_REPARER",
             "codePostal":"63000","ville":"Clermont-Ferrand","modeRemise":"MAIN_PROPRE","motsCles":["velo"],
             "statut":"%s"}
            """;

    @Autowired
    private ServiceAnnonce serviceAnnonce;

    @Autowired
    private ServiceNotification serviceNotification;

    @Autowired
    private PlatformTransactionManager gestionnaire;

    private Long rechercheDeLucie;

    @BeforeEach
    void preparer() {
        rechercheDeLucie = enTransaction(() -> {
            Utilisateur marie = fabrique.utilisateur("marie");
            Utilisateur lucie = fabrique.utilisateur("lucie");
            Utilisateur karim = fabrique.utilisateur("karim");
            karim.activerNotifications(false);
            CritereRecherche velos63 = new CritereRecherche();
            velos63.setDepartement("63");
            velos63.setMotsCles(Set.of("velo"));
            fabrique.recherche(karim, "Tout", new CritereRecherche());
            fabrique.recherche(marie, "Mes propres vélos", velos63.copie());
            return fabrique.recherche(lucie, "Vélos 63", velos63).getId();
        });
    }

    private String publierVelo(String statut) throws Exception {
        return mvc.perform(post("/annonces").header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL).content(VELO_63.formatted(statut)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION).replace("http://localhost", "");
    }

    private int notificationsDe(String pseudo) throws Exception {
        String corps = mvc.perform(get("/moi/notifications").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer(pseudo)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.<Integer>read(corps, "$.page.totalElements");
    }

    @Test
    void publicationParUnTiers_notifieLesRecherchesCorrespondantesApresValidation() throws Exception {
        publierVelo("PUBLIEE");

        mvc.perform(get("/moi/notifications").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$._embedded.notifications", hasSize(1)))
                .andExpect(jsonPath("$._embedded.notifications[0].type").value("NOUVELLE_ANNONCE_RECHERCHE"))
                .andExpect(jsonPath("$._embedded.notifications[0].annonceTitre").value("Vélo de ville"))
                .andExpect(jsonPath("$._embedded.notifications[0].rechercheNom").value("Vélos 63"))
                .andExpect(jsonPath("$._embedded.notifications[0].lue").value(false))
                .andExpect(jsonPath("$._embedded.notifications[0]._links.annonce.href").exists());
        assertThat(notificationsDe("marie")).as("le donneur n'est pas notifié de sa propre annonce").isZero();
        assertThat(notificationsDe("karim")).as("interrupteur global du compte").isZero();
    }

    @Test
    void brouillonPuisPublication_uneSeuleNotification() throws Exception {
        String url = publierVelo("BROUILLON");
        assertThat(notificationsDe("lucie")).isZero();

        for (String statut : new String[]{"PUBLIEE", "RESERVEE", "PUBLIEE"}) {
            mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("marie")).header(HttpHeaders.IF_MATCH, "*")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"statut\":\"" + statut + "\"}"))
                    .andExpect(status().isOk());
        }
        assertThat(notificationsDe("lucie")).isEqualTo(1);
    }

    @Test
    void compteSuspendu_aucuneNotification() throws Exception {
        Long lucie = enTransaction(() -> {
            Utilisateur compte = depotUtilisateur.findByPseudo("lucie").orElseThrow();
            compte.suspendre();
            return compte.getId();
        });

        String url = publierVelo("PUBLIEE");
        assertThat(compter("notification")).as("seule la recherche de Lucie correspondait").isZero();
        Long annonce = Long.valueOf(url.substring(url.lastIndexOf('/') + 1));
        assertThat(serviceNotification.notifierReservation(annonce, lucie)).isFalse();
        assertThat(compter("notification")).isZero();
    }

    @Test
    void annonceNeCorrespondantPas_aucuneNotification() throws Exception {
        mvc.perform(post("/annonces").header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VELO_63.formatted("PUBLIEE").replace("63000", "75011").replace("Clermont-Ferrand", "Paris")))
                .andExpect(status().isCreated());
        assertThat(notificationsDe("lucie")).isZero();
    }

    @Test
    void notificationsDeLaRechercheDesactivees_aucuneNotification() throws Exception {
        mvc.perform(patch("/moi/recherches/" + rechercheDeLucie).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .header(HttpHeaders.IF_MATCH, "*").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"notificationsActivees\":false}"))
                .andExpect(status().isOk());

        publierVelo("PUBLIEE");
        assertThat(notificationsDe("lucie")).isZero();
    }

    @Test
    void publicationAnnulee_aucuneNotification() {
        Long marie = depotUtilisateur.findByPseudo("marie").orElseThrow().getId();
        new TransactionTemplate(gestionnaire).executeWithoutResult(transaction -> {
            serviceAnnonce.creer(marie, new DonneesAnnonce("Vélo fantôme", "Publication finalement annulée",
                    fr.isima.web.dons.domaine.Etat.NEUF, "63000", "Clermont-Ferrand",
                    fr.isima.web.dons.domaine.ModeRemise.MAIN_PROPRE, Set.of("velo"), StatutAnnonce.PUBLIEE));
            transaction.setRollbackOnly();
        });

        assertThat(compter("annonce")).isZero();
        assertThat(compter("notification")).isZero();
    }

    @Test
    void rattrapage_annoncePublieeSansEvenement_notifieeUneSeuleFois() {
        enTransaction(() -> {
            Utilisateur marie = depotUtilisateur.findByPseudo("marie").orElseThrow();
            fabrique.annonce(marie).titre("Vélo arrivé par import").zone("63000", "Clermont-Ferrand")
                    .motsCles("velo").publieeLe(Instant.now().plusSeconds(1)).enregistrer();
        });
        assertThat(compter("notification")).isZero();

        assertThat(serviceNotification.rattraper()).isEqualTo(1);
        assertThat(serviceNotification.rattraper()).isZero();
        assertThat(compter("notification")).isEqualTo(1);
    }

    @Test
    void ressource_marquerLueSupprimerVider() throws Exception {
        publierVelo("PUBLIEE");
        String corps = mvc.perform(get("/moi/notifications").queryParam("lue", "false").accept(HAL)
                        .header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andReturn().getResponse().getContentAsString();
        String url = com.jayway.jsonpath.JsonPath.<String>read(corps, "$._embedded.notifications[0]._links.self.href")
                .replace("http://localhost", "");

        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie"))).andExpect(status().isNotFound());
        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"lue\":true}"))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("lucie")).header(HttpHeaders.IF_MATCH, etag(url, "lucie"))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL).content("{\"lue\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lue").value(true));
        mvc.perform(get("/moi/notifications").queryParam("lue", "false").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$._embedded.notifications").isEmpty());

        Cookie cookie = new Cookie("jeton", jetonPour("lucie"));
        mvc.perform(get("/moi/notifications").accept(MediaType.TEXT_HTML).cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Nouvelle annonce pour « Vélos 63 »")));
        mvc.perform(get("/moi").accept(MediaType.TEXT_HTML).cookie(cookie))
                .andExpect(content().string(containsString("Notifications")));

        mvc.perform(post("/moi/notifications").with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("_method", "DELETE"))
                .andExpect(status().isSeeOther());
        assertThat(notificationsDe("lucie")).isZero();
    }

    @Test
    void supprimerUneNotification_conditionnel() throws Exception {
        publierVelo("PUBLIEE");
        String corps = mvc.perform(get("/moi/notifications").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andReturn().getResponse().getContentAsString();
        String url = com.jayway.jsonpath.JsonPath.<String>read(corps, "$._embedded.notifications[0]._links.self.href")
                .replace("http://localhost", "");

        mvc.perform(delete(url).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(delete(url).header(HttpHeaders.AUTHORIZATION, bearer("lucie")).header(HttpHeaders.IF_MATCH, etag(url, "lucie")))
                .andExpect(status().isNoContent());
        assertThat(notificationsDe("lucie")).isZero();
    }
}
