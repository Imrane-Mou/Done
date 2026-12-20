package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Favoris : PUT/DELETE idempotents, représentation personnalisée, liste, HTML. */
class FavoriTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";

    @Autowired
    private JdbcTemplate jdbc;

    private Utilisateur marie;
    private Annonce velo;

    @BeforeEach
    void preparer() {
        marie = fabrique.utilisateur("marie");
        fabrique.utilisateur("lucie");
        velo = fabrique.annonce(marie).titre("Vélo de ville").enregistrer();
        fabrique.synchroniser();
    }

    private String favori() {
        return "/moi/favoris/" + velo.getId();
    }

    @Test
    void ajouterEtRetirer_idempotents() throws Exception {
        for (int i = 0; i < 2; i++) {
            mvc.perform(put(favori()).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                    .andExpect(status().isNoContent());
        }
        mvc.perform(get(favori()).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.annonceId").value(velo.getId()))
                .andExpect(jsonPath("$.annonce.titre").value("Vélo de ville"))
                .andExpect(jsonPath("$._links.annonce.href").value("http://localhost/annonces/" + velo.getId()));

        for (int i = 0; i < 2; i++) {
            mvc.perform(delete(favori()).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                    .andExpect(status().isNoContent());
        }
        mvc.perform(get(favori()).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(status().isNotFound());
    }

    /**
     * Le favori intègre l'annonce : ses validateurs doivent changer quand elle change, sinon
     * le client garderait un titre (ou un statut) périmé sur un {@code 304}.
     */
    @Test
    void detail_annonceModifiee_plusDe304() throws Exception {
        mvc.perform(put(favori()).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))).andExpect(status().isNoContent());
        // Favori et annonce datés d'une heure plus tôt : Last-Modified (à la seconde) distingue
        // alors leur état de celui qui suit la modification de l'annonce.
        fabrique.synchroniser();
        jdbc.update("update favori set date_ajout = date_ajout - interval '1' hour");
        jdbc.update("update annonce set date_modification = date_modification - interval '1' hour where id = ?",
                velo.getId());
        fabrique.synchroniser();
        var avant = mvc.perform(get(favori()).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(status().isOk()).andReturn().getResponse();
        String etag = avant.getHeader(HttpHeaders.ETAG);
        String date = avant.getHeader(HttpHeaders.LAST_MODIFIED);
        mvc.perform(get(favori()).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());
        mvc.perform(get(favori()).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .header(HttpHeaders.IF_MODIFIED_SINCE, date))
                .andExpect(status().isNotModified());

        String annonce = "/annonces/" + velo.getId();
        mvc.perform(patch(annonce).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .header(HttpHeaders.IF_MATCH, etag(annonce, "marie"))
                        .contentType("application/merge-patch+json").content("{\"titre\":\"Vélo de course\"}"))
                .andExpect(status().isOk());
        fabrique.synchroniser();

        mvc.perform(get(favori()).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.annonce.titre").value("Vélo de course"));
        mvc.perform(get(favori()).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .header(HttpHeaders.IF_MODIFIED_SINCE, date))
                .andExpect(status().isOk());
    }

    @Test
    void ajouter_brouillonDAutrui_404() throws Exception {
        Annonce brouillon = fabrique.annonce(marie).titre("Brouillon de Marie").statut(StatutAnnonce.BROUILLON).enregistrer();
        mvc.perform(put("/moi/favoris/" + brouillon.getId()).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(status().isNotFound());
    }

    @Test
    void anonyme_401() throws Exception {
        mvc.perform(put(favori()).accept(MediaType.APPLICATION_JSON)).andExpect(status().isUnauthorized());
        mvc.perform(get("/moi/favoris").accept(MediaType.APPLICATION_JSON)).andExpect(status().isUnauthorized());
    }

    @Test
    void representationDeLAnnonce_enFavoriEtEtagPersonnalises() throws Exception {
        String url = "/annonces/" + velo.getId();
        String avant = mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$.enFavori").value(false))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);

        mvc.perform(put(favori()).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))).andExpect(status().isNoContent());

        // La version de l'annonce n'a pas changé, mais sa représentation pour Lucie oui : pas de 304 périmé.
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie"))
                        .header(HttpHeaders.IF_NONE_MATCH, avant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enFavori").value(true));
        mvc.perform(get(url).accept(HAL)).andExpect(jsonPath("$.enFavori").doesNotExist());
        mvc.perform(get("/annonces").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$._embedded.annonces[0].enFavori").value(true));
    }

    @Test
    void halForms_affordanceSelonEtat() throws Exception {
        String url = "/annonces/" + velo.getId();
        mvc.perform(get(url).accept("application/prs.hal-forms+json").header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$._links.favori.href").value("http://localhost" + favori()))
                .andExpect(jsonPath("$._templates.default.method").value("PUT"))
                .andExpect(jsonPath("$._templates.default.target").value("http://localhost" + favori()));

        mvc.perform(put(favori()).header(HttpHeaders.AUTHORIZATION, bearer("lucie")));

        mvc.perform(get(url).accept("application/prs.hal-forms+json").header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(jsonPath("$._templates.default.method").value("DELETE"));
    }

    @Test
    void liste_annoncesConsultablesSeulement() throws Exception {
        Annonce table = fabrique.annonce(marie).titre("Table basse").enregistrer();
        fabrique.synchroniser();
        mvc.perform(put(favori()).header(HttpHeaders.AUTHORIZATION, bearer("lucie")));
        mvc.perform(put("/moi/favoris/" + table.getId()).header(HttpHeaders.AUTHORIZATION, bearer("lucie")));
        mvc.perform(delete("/annonces/" + table.getId()).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                .header(HttpHeaders.IF_MATCH, "*")).andExpect(status().isNoContent());

        mvc.perform(get("/moi/favoris").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.favoris", hasSize(1)))
                .andExpect(jsonPath("$._embedded.favoris[0].annonce.titre").value("Vélo de ville"))
                .andExpect(jsonPath("$._embedded.favoris[0].annonce.enFavori").value(true));
    }

    @Test
    void html_ajouterDepuisLAnnoncePuisRetirerDepuisLaListe() throws Exception {
        Cookie cookie = new Cookie("jeton", jetonPour("lucie"));
        mvc.perform(get("/annonces/" + velo.getId()).accept(MediaType.TEXT_HTML).cookie(cookie))
                .andExpect(content().string(containsString("Ajouter aux favoris")));

        mvc.perform(post(favori()).with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("_method", "PUT"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        "http://localhost/annonces/" + velo.getId() + "?message=favori-ajoute"));

        mvc.perform(get("/moi/favoris").accept(MediaType.TEXT_HTML).cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Vélo de ville"), containsString("Retirer des favoris"))));

        mvc.perform(post(favori()).with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("_method", "DELETE").param("retour", "favoris"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/moi/favoris?message=favori-retire"));
        assertThat(mvc.perform(get(favori()).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("lucie")))
                .andReturn().getResponse().getStatus()).isEqualTo(404);
    }
}
