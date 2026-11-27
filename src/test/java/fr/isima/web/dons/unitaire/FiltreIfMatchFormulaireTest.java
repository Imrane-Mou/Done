package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.web.support.FiltreIfMatchFormulaire;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;

class FiltreIfMatchFormulaireTest {

    private final FiltreIfMatchFormulaire filtre = new FiltreIfMatchFormulaire();

    private HttpServletRequest filtrer(MockHttpServletRequest requete) throws Exception {
        MockFilterChain chaine = new MockFilterChain();
        filtre.doFilter(requete, new MockHttpServletResponse(), chaine);
        return (HttpServletRequest) chaine.getRequest();
    }

    private static MockHttpServletRequest formulaire() {
        MockHttpServletRequest requete = new MockHttpServletRequest("POST", "/annonces/42");
        requete.setContentType(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
        requete.addParameter("_method", "PUT");
        requete.addParameter("_etag", "\"annonce-42-7-html-p\"");
        return requete;
    }

    @Test
    void formulaireAvecChampEtag_recopieDansIfMatch() throws Exception {
        HttpServletRequest resultat = filtrer(formulaire());

        assertThat(resultat.getHeader(HttpHeaders.IF_MATCH)).isEqualTo("\"annonce-42-7-html-p\"");
        assertThat(Collections.list(resultat.getHeaders("if-match"))).containsExactly("\"annonce-42-7-html-p\"");
        assertThat(Collections.list(resultat.getHeaderNames())).contains(HttpHeaders.IF_MATCH);
    }

    @Test
    void ifMatchDejaPresent_conserve() throws Exception {
        MockHttpServletRequest requete = formulaire();
        requete.addHeader(HttpHeaders.IF_MATCH, "\"annonce-42-8-hal\"");

        assertThat(filtrer(requete).getHeader(HttpHeaders.IF_MATCH)).isEqualTo("\"annonce-42-8-hal\"");
    }

    @Test
    void requeteJson_inchangee() throws Exception {
        MockHttpServletRequest requete = new MockHttpServletRequest("PUT", "/annonces/42");
        requete.setContentType(MediaType.APPLICATION_JSON_VALUE);
        requete.addParameter("_etag", "\"annonce-42-7-hal\"");

        assertThat(filtrer(requete).getHeader(HttpHeaders.IF_MATCH)).isNull();
    }

    @Test
    void formulaireSansChampEtag_inchange() throws Exception {
        MockHttpServletRequest requete = new MockHttpServletRequest("POST", "/annonces");
        requete.setContentType(MediaType.APPLICATION_FORM_URLENCODED_VALUE);

        assertThat(filtrer(requete).getHeader(HttpHeaders.IF_MATCH)).isNull();
    }
}
