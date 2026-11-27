package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.domaine.Annonce;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Écritures conditionnelles : If-Match obligatoire (428), version vérifiée (412). */
class EcrituresConditionnellesTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";
    private static final String CONTENU = """
            {"titre":"Vélo de course","description":"Cadre aluminium, très léger","etat":"BON_ETAT",
             "codePostal":"63000","ville":"Clermont-Ferrand","modeRemise":"MAIN_PROPRE","motsCles":["velo"]}
            """;

    private String url;
    private long id;

    @BeforeEach
    void preparer() {
        Annonce annonce = fabrique.annonce(fabrique.utilisateur("marie")).titre("Vélo de ville").enregistrer();
        fabrique.synchroniser();
        id = annonce.getId();
        url = "/annonces/" + id;
    }

    private MockHttpServletRequestBuilder remplacer() {
        return put(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                .contentType(MediaType.APPLICATION_JSON).accept(HAL).content(CONTENU);
    }

    @Test
    void put_sansIfMatch_428() throws Exception {
        mvc.perform(remplacer()).andExpect(status().isPreconditionRequired());
    }

    @Test
    void put_etagPerime_412() throws Exception {
        String etag = etag(url, "marie");
        mvc.perform(remplacer().header(HttpHeaders.IF_MATCH, etag)).andExpect(status().isOk());

        mvc.perform(remplacer().header(HttpHeaders.IF_MATCH, etag)).andExpect(status().isPreconditionFailed());
    }

    @Test
    void put_bonEtag_200EtNouveauxValidateurs() throws Exception {
        String etag = etag(url, "marie");

        String nouveau = mvc.perform(remplacer().header(HttpHeaders.IF_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Vélo de course"))
                .andExpect(header().exists(HttpHeaders.LAST_MODIFIED))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);

        assertThat(nouveau).isEqualTo("\"annonce-" + id + "-1-hal-p\"").isNotEqualTo(etag);
        // L'ETag renvoyé par l'écriture permet d'enchaîner sans relire.
        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("marie")).header(HttpHeaders.IF_MATCH, nouveau)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"statut\":\"RESERVEE\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void put_etagDUneAutreRepresentationDeLaMemeVersion_accepte() throws Exception {
        mvc.perform(remplacer().header(HttpHeaders.IF_MATCH, "\"annonce-" + id + "-0-html\""))
                .andExpect(status().isOk());
    }

    @Test
    void put_etoile_accepte() throws Exception {
        mvc.perform(remplacer().header(HttpHeaders.IF_MATCH, "*")).andExpect(status().isOk());
    }

    @Test
    void put_etagFaibleOuDAutreRessource_412() throws Exception {
        mvc.perform(remplacer().header(HttpHeaders.IF_MATCH, "W/\"annonce-" + id + "-0-hal\""))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(remplacer().header(HttpHeaders.IF_MATCH, "\"annonce-" + (id + 1) + "-0-hal\""))
                .andExpect(status().isPreconditionFailed());
    }

    @Test
    void patch_sansIfMatch_428_etPerime_412() throws Exception {
        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"statut\":\"RESERVEE\"}"))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .header(HttpHeaders.IF_MATCH, "\"annonce-" + id + "-5-hal\"")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"statut\":\"RESERVEE\"}"))
                .andExpect(status().isPreconditionFailed());
    }

    @Test
    void delete_sansIfMatch_428_puisAvecBonEtag_204() throws Exception {
        mvc.perform(delete(url).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(delete(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .header(HttpHeaders.IF_MATCH, etag(url, "marie")))
                .andExpect(status().isNoContent());
    }

    @Test
    void preconditionRequise_messageExplicite() throws Exception {
        mvc.perform(remplacer().accept(MediaType.APPLICATION_PROBLEM_JSON, MediaType.APPLICATION_JSON))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.detail", containsString("If-Match")));
    }

    @Test
    void lecture_nonAffecteeParIfMatchAbsent() throws Exception {
        mvc.perform(get(url).accept(HAL)).andExpect(status().isOk());
    }
}
