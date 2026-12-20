package fr.isima.web.dons.web;

import fr.isima.web.dons.depot.VersionAnnonce;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Zone;
import fr.isima.web.dons.service.ServiceAnnonce;
import fr.isima.web.dons.service.ServiceFavori;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/** Une URL, plusieurs représentations, choisies par {@code Accept} uniquement. */
@WebMvcTest(ControleurAnnonce.class)
@Import({AssembleurAnnonce.class, FormatDates.class, Navigation.class, Moderation.class})
class NegociationContenuTest extends TrancheWebBase {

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

    @BeforeEach
    void preparer() {
        Annonce annonce = avecId(new Annonce(utilisateur(1, "marie"), "Vélo de ville", "Cadre acier, freins à changer",
                Etat.A_REPARER, new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, categorie(1, "Divers")), 42L);
        annonce.changerStatut(StatutAnnonce.PUBLIEE, Instant.parse("2026-11-20T09:12:00Z"));
        ReflectionTestUtils.setField(annonce, "version", 0L);
        when(service.consulter(eq(42L), any())).thenReturn(annonce);
        when(service.versionConsultable(eq(42L), any())).thenReturn(
                new VersionAnnonce(42L, 0L, Instant.parse("2026-11-21T14:03:00Z"), StatutAnnonce.PUBLIEE, 1L, 0L));
    }

    @Test
    void acceptHtml_pageHtml() throws Exception {
        mvc.perform(get("/annonces/42").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(view().name("annonce/detail"));
    }

    @Test
    void acceptNavigateur_pageHtml() throws Exception {
        mvc.perform(get("/annonces/42").header(HttpHeaders.ACCEPT,
                        "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML));
    }

    @Test
    void sansAccept_htmlParDefaut() throws Exception {
        mvc.perform(get("/annonces/42"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML));
    }

    @Test
    void acceptJson_halLisibleParUnClientNaif() throws Exception {
        mvc.perform(get("/annonces/42").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.titre").value("Vélo de ville"))
                .andExpect(jsonPath("$._links.self.href").value("http://localhost/annonces/42"));
    }

    @Test
    void acceptHal_hal() throws Exception {
        mvc.perform(get("/annonces/42").accept("application/hal+json"))
                .andExpect(content().contentTypeCompatibleWith("application/hal+json"));
    }

    @Test
    void acceptXml_406AvecProbleme() throws Exception {
        mvc.perform(get("/annonces/42").accept(MediaType.APPLICATION_XML))
                .andExpect(status().isNotAcceptable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("http://localhost/documentation/erreurs/representation-indisponible"))
                .andExpect(jsonPath("$.detail", containsString("application/hal+json")));
    }

    @Test
    void preferencesPonderees_htmlSiXmlIndisponible() throws Exception {
        mvc.perform(get("/annonces/42").header(HttpHeaders.ACCEPT, "application/xml, text/html;q=0.5"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML));
    }

    @Test
    void reponseNegociee_varyAccept() throws Exception {
        for (MediaType type : new MediaType[]{MediaType.TEXT_HTML, MediaType.APPLICATION_JSON}) {
            mvc.perform(get("/annonces/42").accept(type))
                    .andExpect(header().stringValues(HttpHeaders.VARY, hasItem(containsString("Accept"))));
        }
    }

    @Test
    void pasDExtensionNiDeParametreDeFormat() throws Exception {
        mvc.perform(get("/annonces/42").queryParam("format", "json"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML));
        mvc.perform(get("/annonces/42.json").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().is4xxClientError());
    }
}
