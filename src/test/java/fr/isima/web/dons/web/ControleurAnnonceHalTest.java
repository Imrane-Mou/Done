package fr.isima.web.dons.web;

import fr.isima.web.dons.depot.VersionAnnonce;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.MotCle;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.domaine.Zone;
import fr.isima.web.dons.service.ServiceAnnonce;
import fr.isima.web.dons.web.annonce.AssembleurAnnonce;
import fr.isima.web.dons.web.annonce.ControleurAnnonce;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Représentation HAL / HAL-FORMS des annonces : liens et affordances selon les droits. */
@WebMvcTest(ControleurAnnonce.class)
@Import(AssembleurAnnonce.class)
class ControleurAnnonceHalTest extends TrancheWebBase {

    private static final String HAL = "application/hal+json";
    private static final String HAL_FORMS = "application/prs.hal-forms+json";

    @MockitoBean
    private ServiceAnnonce service;

    @MockitoBean
    private fr.isima.web.dons.service.ServiceCategorie serviceCategorie;

    @MockitoBean
    private fr.isima.web.dons.service.ServiceFavori serviceFavori;

    @MockitoBean
    private fr.isima.web.dons.service.ServiceUtilisateur serviceUtilisateur;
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
        org.springframework.test.util.ReflectionTestUtils.setField(annonce, "version", 0L);
        when(service.consulter(eq(42L), any())).thenReturn(annonce);
        when(service.versionConsultable(eq(42L), any())).thenReturn(
                new VersionAnnonce(42L, 0L, Instant.parse("2026-11-21T14:03:00Z"), StatutAnnonce.PUBLIEE, 1L, 0L));
    }

    @Test
    void detail_anonymeEnHal_donneesEtLiensSansAffordance() throws Exception {
        mvc.perform(get("/annonces/42").accept(HAL))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(HAL))
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.etat").value("A_REPARER"))
                .andExpect(jsonPath("$.etatLibelle").value("À réparer"))
                .andExpect(jsonPath("$.zone.departement").value("63"))
                .andExpect(jsonPath("$.motsCles[0]").value("velo"))
                .andExpect(jsonPath("$.donneurPseudo").value("marie"))
                .andExpect(jsonPath("$.enFavori").doesNotExist())
                .andExpect(jsonPath("$._links.self.href").value("http://localhost/annonces/42"))
                .andExpect(jsonPath("$._links.donneur.href").value("http://localhost/utilisateurs/marie"))
                .andExpect(jsonPath("$._links.mots-cles.href").value("http://localhost/annonces/42/mots-cles"))
                .andExpect(jsonPath("$._links.collection.href").value("http://localhost/annonces"))
                .andExpect(jsonPath("$._templates").doesNotExist());
    }

    @Test
    void detail_proprietaireEnHalForms_affordancesDEcriture() throws Exception {
        mvc.perform(get("/annonces/42").accept(HAL_FORMS).with(user(principal(marie))))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(HAL_FORMS))
                .andExpect(jsonPath("$._templates.*.method", hasItems("PUT", "PATCH", "DELETE")))
                // HAL-FORMS : le premier template s'appelle « default » ; sans « target », la cible est self
                .andExpect(jsonPath("$._templates.default.method").value("PUT"))
                .andExpect(jsonPath("$._templates.modifierPartiellement.method").value("PATCH"))
                .andExpect(jsonPath("$._templates.supprimer.method").value("DELETE"))
                .andExpect(jsonPath("$._templates.default.properties[?(@.name == 'etat')].options.inline[0]")
                        .value("NEUF"))
                .andExpect(jsonPath("$._templates.default.properties[?(@.name == 'titre')].required").value(true))
                .andExpect(jsonPath("$._templates.default.properties[?(@.name == 'titre')].maxLength").value(120))
                .andExpect(jsonPath("$._templates.default.properties[?(@.name == 'codePostal')].regex")
                        .value("\\d{5}"));
    }

    @Test
    void detail_tiersAuthentifieEnHalForms_aucuneAffordanceDuDonneur() throws Exception {
        mvc.perform(get("/annonces/42").accept(HAL_FORMS).with(user(principal(paul))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._links.self.href").value("http://localhost/annonces/42"))
                // Seule écriture offerte à un tiers : la mise en favori (autre ressource).
                .andExpect(jsonPath("$._templates.default.target").value("http://localhost/moi/favoris/42"))
                .andExpect(jsonPath("$._templates.modifierPartiellement").doesNotExist())
                .andExpect(jsonPath("$._templates.supprimer").doesNotExist())
                .andExpect(jsonPath("$._templates.*.method", not(hasItems("PATCH"))));
    }

    @Test
    void detail_acceptJson_halParDefaut() throws Exception {
        mvc.perform(get("/annonces/42").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._links.self.href").exists());
    }

    @Test
    void collection_liensDePaginationConserventLesFiltres() throws Exception {
        when(service.rechercher(any(), any())).thenReturn(
                new PageImpl<>(List.of(annonce), PageRequest.of(1, 2), 5));

        mvc.perform(get("/annonces").accept(HAL)
                        .queryParam("departement", "63").queryParam("etats", "NEUF", "USAGE")
                        .queryParam("tri", "titre").queryParam("page", "1").queryParam("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.annonces[0].id").value(42))
                .andExpect(jsonPath("$.page.size").value(2))
                .andExpect(jsonPath("$.page.number").value(1))
                .andExpect(jsonPath("$.page.totalElements").value(5))
                .andExpect(jsonPath("$.page.totalPages").value(3))
                .andExpect(jsonPath("$._links.next.href", allOf(containsString("departement=63"),
                        containsString("etats=NEUF"), containsString("etats=USAGE"), containsString("tri=titre"),
                        containsString("page=2"), containsString("size=2"))))
                .andExpect(jsonPath("$._links.prev.href", containsString("page=0")))
                .andExpect(jsonPath("$._links.first.href", containsString("page=0")))
                .andExpect(jsonPath("$._links.last.href", containsString("page=2")))
                .andExpect(jsonPath("$._links.self.href", containsString("page=1")));
    }

    @Test
    void collection_vide_tableauEmbarqueVide() throws Exception {
        when(service.rechercher(any(), any())).thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        mvc.perform(get("/annonces").accept(HAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.annonces").isEmpty())
                .andExpect(jsonPath("$._links.next").doesNotExist());
    }

    @Test
    void collection_authentifieEnHalForms_affordanceDeCreation() throws Exception {
        when(service.rechercher(any(), any())).thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        mvc.perform(get("/annonces").accept(HAL_FORMS).with(user(principal(paul))))
                .andExpect(jsonPath("$._templates.default.method").value("POST"));
        mvc.perform(get("/annonces").accept(HAL_FORMS))
                .andExpect(jsonPath("$._templates").doesNotExist());
    }

    @Test
    void collection_triInconnu_400() throws Exception {
        mvc.perform(get("/annonces").accept(HAL).queryParam("tri", "prix"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void collection_etatInconnu_400() throws Exception {
        mvc.perform(get("/annonces").accept(HAL).queryParam("etats", "CASSE"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void collection_donneurMoiAnonyme_401() throws Exception {
        mvc.perform(get("/annonces").accept(HAL).queryParam("donneur", "moi"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void creer_anonyme_401() throws Exception {
        mvc.perform(post("/annonces").accept(HAL).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void creer_corpsInvalide_400() throws Exception {
        mvc.perform(post("/annonces").accept(HAL).with(user(principal(marie)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"titre\":\"abc\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void creer_valide_201AvecLocation() throws Exception {
        when(service.creer(eq(1L), any())).thenReturn(annonce);

        mvc.perform(post("/annonces").accept(HAL).with(user(principal(marie)))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"titre":"Vélo de ville","description":"Cadre acier, freins à changer",
                                 "etat":"A_REPARER","codePostal":"63000","ville":"Clermont-Ferrand",
                                 "modeRemise":"MAIN_PROPRE","motsCles":["velo"],"statut":"PUBLIEE"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/annonces/42"))
                .andExpect(jsonPath("$._links.self.href", not(containsString("{"))));
    }

    @Test
    void detail_inconnu_appelDuService() throws Exception {
        when(service.versionConsultable(eq(7L), isNull())).thenThrow(
                fr.isima.web.dons.service.RessourceIntrouvableException.de("Annonce", 7L));
        mvc.perform(get("/annonces/7").accept(HAL)).andExpect(status().isNotFound());
    }
}
