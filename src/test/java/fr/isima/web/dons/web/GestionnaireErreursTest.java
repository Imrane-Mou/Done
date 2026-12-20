package fr.isima.web.dons.web;

import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.TransitionInterditeException;
import fr.isima.web.dons.service.AccesRefuseException;
import fr.isima.web.dons.service.DoublonException;
import fr.isima.web.dons.service.RessourceIntrouvableException;
import fr.isima.web.dons.service.ServiceAnnonce;
import fr.isima.web.dons.service.ServiceFavori;
import fr.isima.web.dons.service.ServiceUtilisateur;
import fr.isima.web.dons.service.VersionPerimeeException;
import fr.isima.web.dons.web.annonce.AssembleurAnnonce;
import fr.isima.web.dons.web.annonce.ControleurAnnonce;
import fr.isima.web.dons.web.moderation.Moderation;
import fr.isima.web.dons.web.support.FormatDates;
import fr.isima.web.dons.web.support.Navigation;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Table de traduction des exceptions en problèmes RFC 9457 (§14). */
@WebMvcTest(ControleurAnnonce.class)
@Import({AssembleurAnnonce.class, FormatDates.class, Navigation.class, Moderation.class})
class GestionnaireErreursTest extends TrancheWebBase {

    private static final String DOC = "http://localhost/documentation/erreurs/";
    private static final String CORPS = """
            {"titre":"Vélo de ville","description":"Cadre acier, freins à changer","etat":"A_REPARER",
             "codePostal":"63000","ville":"Clermont-Ferrand","modeRemise":"MAIN_PROPRE"}
            """;

    @MockitoBean
    private ServiceAnnonce service;

    @MockitoBean
    private fr.isima.web.dons.service.ServiceCategorie serviceCategorie;
    @MockitoBean
    private ServiceFavori serviceFavori;
    @MockitoBean
    private ServiceUtilisateur serviceUtilisateur;
    @MockitoBean
    private fr.isima.web.dons.service.ServiceAvis serviceAvis;

    private static ResultActions probleme(ResultActions resultat, int statut, String code) throws Exception {
        return resultat.andExpect(status().is(statut))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(jsonPath("$.status").value(statut))
                .andExpect(jsonPath("$.type").value(DOC + code))
                .andExpect(jsonPath("$.title").isNotEmpty())
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.instance").isNotEmpty());
    }

    @Test
    void introuvable_404() throws Exception {
        when(service.versionConsultable(eq(42L), any())).thenThrow(RessourceIntrouvableException.de("Annonce", 42L));
        ResultActions resultat = mvc.perform(get("/annonces/42").accept("application/hal+json"));
        probleme(resultat, 404, "introuvable");
        resultat.andExpect(jsonPath("$.instance").value("/annonces/42"));
    }

    @Test
    void regleMetier_422() throws Exception {
        when(service.creer(anyLong(), any())).thenThrow(new RegleMetierException("Code postal invalide"));
        probleme(mvc.perform(post("/annonces").with(user(principal(utilisateur(1, "marie"))))
                .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON).content(CORPS)), 422, "regle-metier");
    }

    @Test
    void transitionInterdite_409AvecStatuts() throws Exception {
        when(service.modifierPartiellement(eq(42L), anyLong(), any(), any()))
                .thenThrow(new TransitionInterditeException(StatutAnnonce.PUBLIEE, StatutAnnonce.BROUILLON));
        ResultActions resultat = mvc.perform(patch("/annonces/42").with(user(principal(utilisateur(1, "marie"))))
                .header(HttpHeaders.IF_MATCH, "*").contentType(MediaType.APPLICATION_JSON)
                .content("{\"statut\":\"BROUILLON\"}"));
        probleme(resultat, 409, "transition-interdite");
        resultat.andExpect(jsonPath("$.depuis").value("PUBLIEE")).andExpect(jsonPath("$.vers").value("BROUILLON"));
    }

    @Test
    void verrouillageOptimiste_409ConflitConcurrent() throws Exception {
        when(service.remplacer(eq(42L), anyLong(), any(), any()))
                .thenThrow(new ObjectOptimisticLockingFailureException(Object.class, 42L));
        probleme(mvc.perform(put("/annonces/42").with(user(principal(utilisateur(1, "marie"))))
                .header(HttpHeaders.IF_MATCH, "*").contentType(MediaType.APPLICATION_JSON).content(CORPS)),
                409, "conflit-concurrent");
    }

    /** Verrou pessimiste non obtenu à temps (ou interblocage) : conflit passager, pas une erreur 500. */
    @Test
    void verrouPessimisteIndisponible_409ConflitConcurrent() throws Exception {
        when(service.remplacer(eq(42L), anyLong(), any(), any()))
                .thenThrow(new CannotAcquireLockException("Timeout trying to lock table"));
        probleme(mvc.perform(put("/annonces/42").with(user(principal(utilisateur(1, "marie"))))
                .header(HttpHeaders.IF_MATCH, "*").contentType(MediaType.APPLICATION_JSON).content(CORPS)),
                409, "conflit-concurrent");
    }

    @Test
    void versionPerimee_412() throws Exception {
        when(service.remplacer(eq(42L), anyLong(), any(), any())).thenThrow(new VersionPerimeeException());
        probleme(mvc.perform(put("/annonces/42").with(user(principal(utilisateur(1, "marie"))))
                .header(HttpHeaders.IF_MATCH, "\"annonce-42-1-hal\"").contentType(MediaType.APPLICATION_JSON).content(CORPS)),
                412, "precondition-echouee");
    }

    @Test
    void preconditionRequise_428() throws Exception {
        ResultActions resultat = mvc.perform(put("/annonces/42").with(user(principal(utilisateur(1, "marie"))))
                .contentType(MediaType.APPLICATION_JSON).content(CORPS));
        probleme(resultat, 428, "precondition-requise");
        resultat.andExpect(jsonPath("$.title").value("Précondition requise"))
                .andExpect(jsonPath("$.detail").value(startsWith("Cette modification doit être conditionnelle")));
    }

    @Test
    void doublon_409() throws Exception {
        when(service.creer(anyLong(), any())).thenThrow(new DataIntegrityViolationException("uk_mot_cle_libelle"));
        probleme(mvc.perform(post("/annonces").with(user(principal(utilisateur(1, "marie"))))
                .contentType(MediaType.APPLICATION_JSON).content(CORPS)), 409, "doublon");
    }

    @Test
    void doublonExplicite_409AvecChamp() throws Exception {
        when(service.creer(anyLong(), any())).thenThrow(new DoublonException("titre", "Déjà utilisé"));
        mvc.perform(post("/annonces").with(user(principal(utilisateur(1, "marie"))))
                        .contentType(MediaType.APPLICATION_JSON).content(CORPS))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.champ").value("titre"));
    }

    @Test
    void validation_400AvecErreursParChamp() throws Exception {
        ResultActions resultat = mvc.perform(post("/annonces").with(user(principal(utilisateur(1, "marie"))))
                .contentType(MediaType.APPLICATION_JSON).content("{\"titre\":\"abc\",\"codePostal\":\"630\"}"));
        probleme(resultat, 400, "validation");
        resultat.andExpect(jsonPath("$.erreurs[*].champ", hasItem("titre")))
                .andExpect(jsonPath("$.erreurs[*].champ", hasItem("codePostal")))
                .andExpect(jsonPath("$.erreurs[0].message").isNotEmpty());
    }

    @Test
    void methodeNonAutorisee_405AvecAllow() throws Exception {
        ResultActions resultat = mvc.perform(delete("/annonces").with(user(principal(utilisateur(1, "marie"))))
                .accept(MediaType.APPLICATION_JSON));
        probleme(resultat, 405, "methode-non-autorisee");
        resultat.andExpect(header().exists(HttpHeaders.ALLOW));
    }

    @Test
    void typeNonSupporte_415() throws Exception {
        probleme(mvc.perform(post("/annonces").with(user(principal(utilisateur(1, "marie"))))
                .contentType(MediaType.TEXT_PLAIN).accept(MediaType.APPLICATION_JSON).content("vélo")),
                415, "type-non-supporte");
    }

    @Test
    void parametreInvalide_400() throws Exception {
        probleme(mvc.perform(get("/annonces").queryParam("tri", "prix").accept(MediaType.APPLICATION_JSON)),
                400, "validation");
    }

    /**
     * Valeur non convertible : message en français qui liste les valeurs possibles d'une
     * énumération, sans le message technique de Spring (types Java, annotations JPA).
     */
    @Test
    void valeurNonConvertible_400MessageEnFrancaisSansDetailInterne() throws Exception {
        probleme(mvc.perform(get("/annonces").queryParam("etats", "FOO").accept(MediaType.APPLICATION_JSON)),
                400, "validation")
                .andExpect(jsonPath("$.erreurs[0].champ").value("etats"))
                .andExpect(jsonPath("$.erreurs[0].message").value(allOf(containsString("« FOO »"),
                        containsString("NEUF"), containsString("A_REPARER"),
                        not(containsString("java")), not(containsString("hibernate")))));
        probleme(mvc.perform(get("/annonces/abc").accept(MediaType.APPLICATION_JSON)), 400, "validation")
                .andExpect(jsonPath("$.detail").value(allOf(containsString("« abc »"), containsString("nombre entier"),
                        not(containsString("Failed")))));
        mvc.perform(get("/annonces").queryParam("etats", "FOO").accept(MediaType.TEXT_HTML))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(allOf(containsString("« FOO »"), not(containsString("hibernate")),
                        not(containsString("Failed")))));
    }

    @Test
    void accesRefuse_403PourUnConnecte_401PourUnAnonyme() throws Exception {
        when(service.retirer(eq(42L), anyLong(), any())).thenThrow(new AccesRefuseException("Seul le donneur"));
        probleme(mvc.perform(delete("/annonces/42").with(user(principal(utilisateur(2, "paul"))))
                .header(HttpHeaders.IF_MATCH, "*").accept(MediaType.APPLICATION_JSON)), 403, "acces-refuse");
        mvc.perform(delete("/annonces/42").header(HttpHeaders.IF_MATCH, "*").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void navigateur_renvoiVersLaPageDErreur() throws Exception {
        when(service.versionConsultable(eq(7L), any())).thenThrow(RessourceIntrouvableException.de("Annonce", 7L));
        mvc.perform(get("/annonces/7").accept(MediaType.TEXT_HTML))
                .andExpect(status().isNotFound())
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getErrorMessage())
                        .contains("Annonce introuvable"));
    }
}
