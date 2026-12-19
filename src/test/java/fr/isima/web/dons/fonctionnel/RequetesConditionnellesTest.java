package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.web.support.EmpreinteDeploiement;
import fr.isima.web.dons.domaine.Utilisateur;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Lectures conditionnelles : If-None-Match, If-Modified-Since, 304 sans corps. */
class RequetesConditionnellesTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";

    private Utilisateur marie;
    private String url;

    @BeforeEach
    void preparer() {
        marie = fabrique.utilisateur("marie");
        Annonce annonce = fabrique.annonce(marie).titre("Vélo de ville").motsCles("velo").enregistrer();
        fabrique.synchroniser();
        url = "/annonces/" + annonce.getId();
    }

    private MvcResult lire(String chemin, String accept) throws Exception {
        return mvc.perform(get(chemin).accept(accept)).andExpect(status().isOk()).andReturn();
    }

    @Test
    void detail_premiereLecture_validateursEtPolitiqueDeCache() throws Exception {
        MvcResult resultat = lire(url, HAL);

        String id = url.substring(url.lastIndexOf('/') + 1);
        assertThat(resultat.getResponse().getHeaders(HttpHeaders.ETAG))
                // version de l'annonce, puis de sa catégorie (c0) ; empreinte du déploiement
                .containsExactly("\"annonce-" + id + "-0-hal-c0-" + EmpreinteDeploiement.valeur() + "\"");
        assertThat(resultat.getResponse().getHeaders(HttpHeaders.CACHE_CONTROL)).hasSize(1);
        assertThat(resultat.getResponse().getHeaders(HttpHeaders.LAST_MODIFIED)).hasSize(1);
        assertThat(resultat.getResponse().getHeader(HttpHeaders.LAST_MODIFIED)).isNotBlank();
        assertThat(resultat.getResponse().getHeader(HttpHeaders.CACHE_CONTROL))
                .contains("public").contains("max-age=30").contains("must-revalidate");
    }

    /**
     * Après un déploiement, les données n'ont pas changé mais la représentation peut
     * l'avoir fait (gabarit, feuille de style) : l'ETag d'une version précédente de
     * l'application ne doit pas obtenir de {@code 304}.
     */
    @Test
    void detail_etagDUnDeploiementPrecedent_200NonPas304() throws Exception {
        String etag = lire(url, "text/html").getResponse().getHeader(HttpHeaders.ETAG);
        String deploiementPrecedent = etag.replace(EmpreinteDeploiement.valeur(), "00000000");

        mvc.perform(get(url).accept("text/html").header(HttpHeaders.IF_NONE_MATCH, deploiementPrecedent))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, etag));
        mvc.perform(get(url).accept("text/html").header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());
    }

    @Test
    void detail_ifNoneMatchIdentique_304SansCorpsAvecEnTetes() throws Exception {
        String etag = lire(url, HAL).getResponse().getHeader(HttpHeaders.ETAG);

        mvc.perform(get(url).accept(HAL).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified())
                .andExpect(content().string(""))
                .andExpect(header().stringValues(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.iterableWithSize(1)))
                .andExpect(header().string(HttpHeaders.ETAG, etag))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("max-age=30")))
                .andExpect(header().string(HttpHeaders.VARY, containsString("Accept")));
    }

    @Test
    void detail_ifModifiedSince_304() throws Exception {
        String derniereModification = lire(url, HAL).getResponse().getHeader(HttpHeaders.LAST_MODIFIED);

        mvc.perform(get(url).accept(HAL).header(HttpHeaders.IF_MODIFIED_SINCE, derniereModification))
                .andExpect(status().isNotModified());
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.IF_MODIFIED_SINCE, "Sat, 01 Jan 2000 00:00:00 GMT"))
                .andExpect(status().isOk());
    }

    @Test
    void detail_apresModification_nouvelEtagEt200() throws Exception {
        String ancien = lire(url, HAL).getResponse().getHeader(HttpHeaders.ETAG);

        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("marie")).header(HttpHeaders.IF_MATCH, ancien)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"titre\":\"Vélo de ville révisé\"}"))
                .andExpect(status().isOk());

        MvcResult resultat = mvc.perform(get(url).accept(HAL).header(HttpHeaders.IF_NONE_MATCH, ancien))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("révisé")))
                .andReturn();
        assertThat(resultat.getResponse().getHeader(HttpHeaders.ETAG)).isNotEqualTo(ancien).contains("-1-hal");
    }

    @Test
    void detail_representationsDifferentes_etagsDifferents() throws Exception {
        String hal = lire(url, HAL).getResponse().getHeader(HttpHeaders.ETAG);
        String json = lire(url, MediaType.APPLICATION_JSON_VALUE).getResponse().getHeader(HttpHeaders.ETAG);
        String halForms = lire(url, "application/prs.hal-forms+json").getResponse().getHeader(HttpHeaders.ETAG);

        assertThat(hal).isNotEqualTo(json).isNotEqualTo(halForms);
        mvc.perform(get(url).accept(MediaType.APPLICATION_JSON).header(HttpHeaders.IF_NONE_MATCH, hal))
                .andExpect(status().isOk());
    }

    @Test
    void detail_donneurAuthentifie_representationPersonnaliseePrivee() throws Exception {
        MvcResult resultat = mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk()).andReturn();

        assertThat(resultat.getResponse().getHeader(HttpHeaders.ETAG)).endsWith("-hal-c0-p-" + EmpreinteDeploiement.valeur() + "\"");
        assertThat(resultat.getResponse().getHeader(HttpHeaders.CACHE_CONTROL))
                .contains("private").contains("no-cache").doesNotContain("public");
    }

    @Test
    void collection_etagFaible_puis304() throws Exception {
        MvcResult premiere = mvc.perform(get("/annonces").accept(HAL).queryParam("departement", "63"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, startsWith("W/\"")))
                .andExpect(header().stringValues(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.iterableWithSize(1)))
                .andExpect(header().stringValues(HttpHeaders.ETAG, org.hamcrest.Matchers.iterableWithSize(1)))
                .andExpect(header().exists(HttpHeaders.LAST_MODIFIED))
                .andReturn();
        String etag = premiere.getResponse().getHeader(HttpHeaders.ETAG);

        mvc.perform(get("/annonces").accept(HAL).queryParam("departement", "63").header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified())
                .andExpect(content().string(""));
        mvc.perform(get("/annonces").accept(HAL).queryParam("departement", "69").header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk());
    }

    @Test
    void collection_nouvelleAnnonce_etagChange() throws Exception {
        String avant = lire("/annonces", HAL).getResponse().getHeader(HttpHeaders.ETAG);
        fabrique.annonce(marie).titre("Table basse").enregistrer();
        fabrique.synchroniser();

        mvc.perform(get("/annonces").accept(HAL).header(HttpHeaders.IF_NONE_MATCH, avant))
                .andExpect(status().isOk());
    }

    @Test
    void sousRessourceMotsCles_conditionnelle() throws Exception {
        String etag = lire(url + "/mots-cles", HAL).getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(etag).contains("-mots-cles-hal");

        mvc.perform(get(url + "/mots-cles").accept(HAL).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());
    }

    @Test
    void profilUtilisateur_conditionnel() throws Exception {
        String etag = lire("/utilisateurs/marie", HAL).getResponse().getHeader(HttpHeaders.ETAG);

        mvc.perform(get("/utilisateurs/marie").accept(HAL).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());
    }

    @Test
    void annonceInvisible_404MemeAvecIfNoneMatch() throws Exception {
        mvc.perform(get("/annonces/999999").accept(HAL).header(HttpHeaders.IF_NONE_MATCH, "*"))
                .andExpect(status().isNotFound());
    }
}
