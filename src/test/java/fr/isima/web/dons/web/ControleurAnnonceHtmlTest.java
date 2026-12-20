package fr.isima.web.dons.web;

import fr.isima.web.dons.web.support.EmpreinteDeploiement;
import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.depot.VersionAnnonce;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.MotCle;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.domaine.Zone;
import fr.isima.web.dons.service.ServiceAnnonce;
import fr.isima.web.dons.service.ServiceUtilisateur;
import fr.isima.web.dons.web.annonce.AssembleurAnnonce;
import fr.isima.web.dons.web.annonce.ControleurAnnonce;
import fr.isima.web.dons.web.moderation.Moderation;
import fr.isima.web.dons.web.support.FormatDates;
import fr.isima.web.dons.web.support.Navigation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/** Variante HTML de la ressource annonce : vues, formulaires, POST-redirect-GET. */
@WebMvcTest(ControleurAnnonce.class)
@Import({AssembleurAnnonce.class, FormatDates.class, Navigation.class, Moderation.class})
class ControleurAnnonceHtmlTest extends TrancheWebBase {

    @MockitoBean
    private ServiceAnnonce service;

    @MockitoBean
    private fr.isima.web.dons.service.ServiceCategorie serviceCategorie;

    @MockitoBean
    private fr.isima.web.dons.service.ServiceFavori serviceFavori;

    @MockitoBean
    private ServiceUtilisateur serviceUtilisateur;
    @MockitoBean
    private fr.isima.web.dons.service.ServiceAvis serviceAvis;

    private Utilisateur marie;
    private Utilisateur paul;
    private Annonce annonce;

    @BeforeEach
    void preparer() {
        marie = utilisateur(1, "marie");
        paul = utilisateur(2, "paul");
        annonce = avecId(new Annonce(marie, "Vélo de ville", "Cadre acier, freins à changer", Etat.A_REPARER,
                new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, categorie(1, "Divers")), 42L);
        annonce.ajouterMotCle(new MotCle("velo"));
        annonce.changerStatut(StatutAnnonce.PUBLIEE, Instant.parse("2026-11-20T09:12:00Z"));
        ReflectionTestUtils.setField(annonce, "version", 3L);
        when(service.consulter(eq(42L), any())).thenReturn(annonce);
        when(service.consulterModifiable(42L, 1L)).thenReturn(annonce);
        when(service.versionConsultable(eq(42L), any())).thenReturn(
                new VersionAnnonce(42L, 3L, Instant.parse("2026-11-21T14:03:00Z"), StatutAnnonce.PUBLIEE, 1L, 0L));
        when(service.rechercher(any(), any())).thenReturn(new PageImpl<>(List.of(annonce), PageRequest.of(0, 20), 1));
    }

    private static String formulaireValide() {
        return "titre=Vélo+de+ville&description=Cadre+acier,+freins+à+changer&etat=A_REPARER"
               + "&codePostal=63000&ville=Clermont-Ferrand&modeRemise=MAIN_PROPRE&motsCles=velo,+sport";
    }

    @Test
    void liste_html_vueModeleEtRendu() throws Exception {
        mvc.perform(get("/annonces").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(view().name("annonce/liste"))
                .andExpect(model().attributeExists("annonces", "page", "criteres"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(allOf(containsString("Vélo de ville"), containsString("lang=\"fr\""),
                        containsString("Affiner la recherche"))));
    }

    @Test
    void liste_navigateurAcceptStandard_html() throws Exception {
        mvc.perform(get("/annonces").header(HttpHeaders.ACCEPT,
                        "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"))
                .andExpect(status().isOk())
                .andExpect(view().name("annonce/liste"));
    }

    @Test
    void liste_critereInvalide_400EtFormulaireReaffiche() throws Exception {
        mvc.perform(get("/annonces").accept(MediaType.TEXT_HTML).queryParam("codePostal", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(view().name("annonce/liste"))
                .andExpect(model().attributeHasFieldErrors("criteres", "codePostal"));
        verify(service, never()).rechercher(any(), any());
    }

    @Test
    void detail_donneur_actionsAvecEtagDeLaVersionAffichee() throws Exception {
        mvc.perform(get("/annonces/42").accept(MediaType.TEXT_HTML).with(user(principal(marie))))
                .andExpect(status().isOk())
                .andExpect(view().name("annonce/detail"))
                .andExpect(model().attribute("estDonneur", true))
                .andExpect(content().string(allOf(containsString("Gérer l'annonce"),
                        // version de l'annonce (3), puis de sa catégorie (c0), dont la page affiche le nom
                        containsString("value=\"&quot;annonce-42-3-html-c0-p-" + EmpreinteDeploiement.valeur() + "&quot;\""),
                        containsString("Marquer comme réservée"), containsString("name=\"_method\" value=\"PATCH\""))));
    }

    @Test
    void detail_tiers_aucuneActionDeGestion() throws Exception {
        mvc.perform(get("/annonces/42").accept(MediaType.TEXT_HTML).with(user(principal(paul))))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Gérer l'annonce"))));
    }

    @Test
    void nouvelle_anonyme_redirigeVersConnexion() throws Exception {
        mvc.perform(get("/annonces/nouvelle").accept(MediaType.TEXT_HTML))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, containsString("/connexion?retour=%2Fannonces%2Fnouvelle")));
    }

    @Test
    void nouvelle_authentifie_formulairePrerempliAvecLaZoneParDefaut() throws Exception {
        marie.modifierProfil(null, new Zone("63000", "Clermont-Ferrand"));
        when(serviceUtilisateur.parId(1L)).thenReturn(marie);

        mvc.perform(get("/annonces/nouvelle").accept(MediaType.TEXT_HTML).with(user(principal(marie))))
                .andExpect(status().isOk())
                .andExpect(view().name("annonce/formulaire"))
                .andExpect(model().attribute("mode", "creation"))
                .andExpect(content().string(containsString("value=\"Clermont-Ferrand\"")));
    }

    @Test
    void creer_formulaireInvalide_400ReaffichageSansPerteDeSaisie() throws Exception {
        mvc.perform(post("/annonces").with(Csrf.jeton()).with(user(principal(marie))).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("titre", "abc").param("description", "Une description conservée")
                        .param("codePostal", "63000"))
                .andExpect(status().isBadRequest())
                .andExpect(view().name("annonce/formulaire"))
                .andExpect(model().attributeHasFieldErrors("formulaire", "titre", "etat", "ville", "modeRemise"))
                .andExpect(content().string(containsString("Une description conserv")));
        verify(service, never()).creer(any(), any());
    }

    @Test
    void creer_formulaireValide_303VersLAnnonce() throws Exception {
        when(service.creer(eq(1L), any())).thenReturn(annonce);

        mvc.perform(post("/annonces").with(Csrf.jeton()).with(user(principal(marie))).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content(formulaireValide() + "&statut=PUBLIEE"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "/annonces/42?message=annonce-publiee"));
        verify(service).creer(eq(1L), argThat(d -> d.motsCles().containsAll(List.of("velo", "sport"))
                && d.statut() == StatutAnnonce.PUBLIEE));
    }

    @Test
    void creer_navigateurAvecCookieMaisSansJetonCsrf_403() throws Exception {
        // Un navigateur connecté porte toujours le cookie de jeton : c'est lui que la CSRF détournerait.
        mvc.perform(post("/annonces").with(user(principal(marie))).cookie(new jakarta.servlet.http.Cookie("jeton", "x"))
                        .accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).content(formulaireValide()))
                .andExpect(status().isForbidden());
    }

    @Test
    void modifier_methodeDissimuleeEtChampEtag_versionTransmiseAuService() throws Exception {
        when(service.remplacer(eq(42L), eq(1L), any(), any())).thenReturn(annonce);

        mvc.perform(post("/annonces/42").with(Csrf.jeton()).with(user(principal(marie))).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content(formulaireValide() + "&_method=PUT&_etag=%22annonce-42-3-html-p%22"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "/annonces/42?message=annonce-modifiee"));
        verify(service).remplacer(eq(42L), eq(1L), argThat(v -> v.versions().contains(3L)), any());
    }

    @Test
    void modifier_formulaireSansEtag_428() throws Exception {
        mvc.perform(post("/annonces/42").with(Csrf.jeton()).with(user(principal(marie))).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content(formulaireValide() + "&_method=PUT"))
                .andExpect(status().isPreconditionRequired());
    }

    @Test
    void changerStatut_formulairePatch_303() throws Exception {
        when(service.modifierPartiellement(eq(42L), eq(1L), any(), any())).thenReturn(annonce);

        mvc.perform(post("/annonces/42").with(Csrf.jeton()).with(user(principal(marie))).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content("_method=PATCH&_etag=%22annonce-42-3-html-p%22&statut=RESERVEE"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "/annonces/42?message=statut-modifie"));
        verify(service).modifierPartiellement(eq(42L), eq(1L), any(), argThat(d -> d.statut() == StatutAnnonce.RESERVEE));
    }

    @Test
    void retirer_formulaireDelete_303VersMesAnnonces() throws Exception {
        mvc.perform(post("/annonces/42").with(Csrf.jeton()).with(user(principal(marie))).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content("_method=DELETE&_etag=%22annonce-42-3-html-p%22"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "/annonces?donneur=moi&message=annonce-retiree"));
        verify(service).retirer(eq(42L), eq(1L), argThat(v -> v.versions().contains(3L)));
    }
}
