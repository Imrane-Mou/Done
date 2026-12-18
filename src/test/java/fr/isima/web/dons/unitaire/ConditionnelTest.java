package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.domaine.EntiteBase;
import fr.isima.web.dons.domaine.MotCle;
import fr.isima.web.dons.service.VersionAttendue;
import fr.isima.web.dons.service.VersionPerimeeException;
import fr.isima.web.dons.web.support.Conditionnel;
import fr.isima.web.dons.web.support.EmpreinteDeploiement;
import fr.isima.web.dons.web.support.PreconditionRequiseException;
import fr.isima.web.dons.web.support.TypesMedias;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.HandlerMapping;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConditionnelTest {

    private static final MediaType HAL = TypesMedias.HAL_TYPE;

    /** Empreinte de déploiement, dernière composante de tout ETag de représentation. */
    private static final String DEPLOIEMENT = EmpreinteDeploiement.valeur();

    @Test
    void etagRessource_format() {
        assertThat(Conditionnel.etagRessource("annonce", 42L, 7, HAL))
                .isEqualTo("\"annonce-42-7-hal-" + DEPLOIEMENT + "\"");
        assertThat(Conditionnel.etagRessource("annonce", 42L, 7, TypesMedias.HAL_FORMS_TYPE))
                .isEqualTo("\"annonce-42-7-hal-forms-" + DEPLOIEMENT + "\"");
        assertThat(Conditionnel.etagRessource("annonce", 42L, 7, MediaType.TEXT_HTML))
                .isEqualTo("\"annonce-42-7-html-" + DEPLOIEMENT + "\"");
        assertThat(Conditionnel.etagRessource("annonce", 42L, 7, MediaType.APPLICATION_JSON))
                .isEqualTo("\"annonce-42-7-json-" + DEPLOIEMENT + "\"");
        assertThat(DEPLOIEMENT).matches("[0-9a-f]{8}");
    }

    @Test
    void etagImmuable_sansEmpreinteDeDeploiement() {
        assertThat(Conditionnel.etagImmuable("photo", 12L, 0, "jpg")).isEqualTo("\"photo-12-0-jpg\"");
    }

    @Test
    void etagFaible_dependDuDeploiement_etResteLuParIfMatchCommeUneVersion() {
        assertThat(Conditionnel.etagFaible("a:1;b:2")).startsWith("W/\"").isEqualTo(Conditionnel.etagFaible("a:1;b:2"))
                .isNotEqualTo("W/\"" + org.springframework.util.DigestUtils.md5DigestAsHex(
                        "a:1;b:2".getBytes(java.nio.charset.StandardCharsets.UTF_8)) + "\"");
        // Un ETag fort d'une autre version déployée désigne toujours la même version de la ressource.
        MockHttpServletRequest requete = new MockHttpServletRequest();
        requete.addHeader(HttpHeaders.IF_MATCH, "\"annonce-42-7-hal-p-0badcafe\"");
        assertThat(Conditionnel.versionAttendue(requete, "annonce", 42L).versions()).containsExactly(7L);
    }

    @Test
    void etagRessource_etatIdentique_stable() {
        assertThat(Conditionnel.etagRessource("annonce", 42L, 7, HAL))
                .isEqualTo(Conditionnel.etagRessource("annonce", 42L, 7, HAL));
    }

    @Test
    void etagRessource_versionChange_etagChange() {
        assertThat(Conditionnel.etagRessource("annonce", 42L, 8, HAL))
                .isNotEqualTo(Conditionnel.etagRessource("annonce", 42L, 7, HAL));
    }

    @Test
    void etagRessource_typeDeMediaDifferent_etagDifferent() {
        assertThat(Conditionnel.etagRessource("annonce", 42L, 7, MediaType.TEXT_HTML))
                .isNotEqualTo(Conditionnel.etagRessource("annonce", 42L, 7, HAL));
    }

    private static Page<MotCle> page(long... versions) {
        List<MotCle> elements = new java.util.ArrayList<>();
        for (int i = 0; i < versions.length; i++) {
            MotCle motCle = new MotCle("mot" + i);
            ReflectionTestUtils.setField(motCle, "id", (long) i + 1);
            ReflectionTestUtils.setField(motCle, "version", versions[i]);
            elements.add(motCle);
        }
        return new PageImpl<>(elements, PageRequest.of(0, 20), elements.size());
    }

    @Test
    void etagCollection_faible() {
        assertThat(Conditionnel.etagCollection(page(0, 0), HAL, "")).startsWith("W/\"").endsWith("\"");
    }

    @Test
    void etagCollection_memeEtat_stable_etChangeAvecUneVersion() {
        Page<? extends EntiteBase> avant = page(0, 3);
        assertThat(Conditionnel.etagCollection(avant, HAL, "departement=63"))
                .isEqualTo(Conditionnel.etagCollection(page(0, 3), HAL, "departement=63"));
        assertThat(Conditionnel.etagCollection(page(0, 4), HAL, "departement=63"))
                .isNotEqualTo(Conditionnel.etagCollection(avant, HAL, "departement=63"));
    }

    @Test
    void etagCollection_filtresOuMediaDifferents_etagDifferent() {
        Page<? extends EntiteBase> p = page(1);
        String reference = Conditionnel.etagCollection(p, HAL, "departement=63");
        assertThat(Conditionnel.etagCollection(p, HAL, "departement=69")).isNotEqualTo(reference);
        assertThat(Conditionnel.etagCollection(p, MediaType.TEXT_HTML, "departement=63")).isNotEqualTo(reference);
    }

    @Test
    void requeteNormalisee_ordreDesParametresIndifferent() {
        MockHttpServletRequest a = new MockHttpServletRequest();
        a.addParameter("etats", "USAGE", "NEUF");
        a.addParameter("departement", "63");
        MockHttpServletRequest b = new MockHttpServletRequest();
        b.addParameter("departement", "63");
        b.addParameter("etats", "NEUF", "USAGE");

        assertThat(Conditionnel.requeteNormalisee(a)).isEqualTo(Conditionnel.requeteNormalisee(b))
                .isEqualTo("departement=63&etats=NEUF,USAGE");
    }

    @Test
    void nonModifie_ifNoneMatchIdentique_304AvecValidateursEtPolitiqueDeCache() {
        MockHttpServletRequest requete = new MockHttpServletRequest("GET", "/annonces/42");
        requete.addHeader(HttpHeaders.IF_NONE_MATCH, "\"annonce-42-7-hal\"");
        MockHttpServletResponse reponse = new MockHttpServletResponse();

        boolean nonModifie = Conditionnel.nonModifie(new ServletWebRequest(requete, reponse),
                "\"annonce-42-7-hal\"", Instant.parse("2026-11-21T14:03:00.123Z"), CacheControl.noCache());

        assertThat(nonModifie).isTrue();
        assertThat(reponse.getStatus()).isEqualTo(304);
        assertThat(reponse.getHeader(HttpHeaders.ETAG)).isEqualTo("\"annonce-42-7-hal\"");
        assertThat(reponse.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-cache");
        assertThat(reponse.getDateHeader(HttpHeaders.LAST_MODIFIED))
                .isEqualTo(Instant.parse("2026-11-21T14:03:00Z").toEpochMilli());
    }

    @Test
    void nonModifie_etagDifferent_200() {
        MockHttpServletRequest requete = new MockHttpServletRequest("GET", "/annonces/42");
        requete.addHeader(HttpHeaders.IF_NONE_MATCH, "\"annonce-42-6-hal\"");
        MockHttpServletResponse reponse = new MockHttpServletResponse();

        assertThat(Conditionnel.nonModifie(new ServletWebRequest(requete, reponse), "\"annonce-42-7-hal\"",
                Instant.now())).isFalse();
        assertThat(reponse.getStatus()).isEqualTo(200);
    }

    @Test
    void nonModifie_ifModifiedSinceEgalALaDerniereModification_304() {
        Instant modification = Instant.parse("2026-11-21T14:03:00Z");
        MockHttpServletRequest requete = new MockHttpServletRequest("GET", "/annonces/42");
        requete.addHeader(HttpHeaders.IF_MODIFIED_SINCE, modification.toEpochMilli());
        MockHttpServletResponse reponse = new MockHttpServletResponse();

        assertThat(Conditionnel.nonModifie(new ServletWebRequest(requete, reponse), "\"annonce-42-7-hal\"",
                modification.plusMillis(400))).isTrue();
        assertThat(reponse.getStatus()).isEqualTo(304);
    }

    @Test
    void versionAttendue_enTeteAbsent_428() {
        assertThatThrownBy(() -> Conditionnel.versionAttendue(new MockHttpServletRequest(), "annonce", 42L))
                .isInstanceOf(PreconditionRequiseException.class);
    }

    @Test
    void versionAttendue_etoile_quelconque() {
        MockHttpServletRequest requete = new MockHttpServletRequest();
        requete.addHeader(HttpHeaders.IF_MATCH, "*");
        assertThat(Conditionnel.versionAttendue(requete, "annonce", 42L)).isEqualTo(VersionAttendue.QUELCONQUE);
    }

    @Test
    void versionAttendue_etagDeNimporteQuelleRepresentation_versionExtraite() {
        MockHttpServletRequest requete = new MockHttpServletRequest();
        requete.addHeader(HttpHeaders.IF_MATCH, "\"annonce-42-6-html\", \"annonce-42-7-hal-forms-p\"");

        VersionAttendue attendue = Conditionnel.versionAttendue(requete, "annonce", 42L);

        assertThat(attendue.versions()).containsExactlyInAnyOrder(6L, 7L);
        attendue.verifier(7L);
    }

    @Test
    void versionAttendue_etagDUneAutreRessourceOuFaible_jamaisAccepte() {
        MockHttpServletRequest requete = new MockHttpServletRequest();
        requete.addHeader(HttpHeaders.IF_MATCH, "\"annonce-43-7-hal\", W/\"annonce-42-7-hal\", \"lot-42-7-hal\"");

        VersionAttendue attendue = Conditionnel.versionAttendue(requete, "annonce", 42L);

        assertThat(attendue.versions()).isEmpty();
        assertThatThrownBy(() -> attendue.verifier(7L)).isInstanceOf(VersionPerimeeException.class);
    }

    /** Un nombre trop long pour un {@code long} ne désigne aucune version : 412, pas une erreur 500. */
    @Test
    void versionAttendue_nombreTropLongPourUnLong_aucuneVersionSansErreur() {
        MockHttpServletRequest requete = new MockHttpServletRequest();
        requete.addHeader(HttpHeaders.IF_MATCH,
                "\"annonce-42-99999999999999999999999-hal\", \"annonce-99999999999999999999999-7-hal\"");

        VersionAttendue attendue = Conditionnel.versionAttendue(requete, "annonce", 42L);

        assertThat(attendue.versions()).isEmpty();
        assertThatThrownBy(() -> attendue.verifier(7L)).isInstanceOf(VersionPerimeeException.class);
    }

    // ------------------------------------------------- jeton CSRF des pages HTML

    /** Page HTML servie à un utilisateur connecté, dont le formulaire de déconnexion porte {@code jetonCsrf}. */
    private static MockHttpServletRequest pageConnectee(String jetonCsrf) {
        MockHttpServletRequest requete = new MockHttpServletRequest("GET", "/annonces/42");
        requete.setUserPrincipal(() -> "marie");
        requete.setAttribute(HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE, Set.of(MediaType.TEXT_HTML));
        requete.setAttribute(CsrfToken.class.getName(), new DefaultCsrfToken("X-XSRF-TOKEN", "_csrf", jetonCsrf));
        return requete;
    }

    @Test
    void nonModifie_pageHtmlDUnUtilisateurConnecte_etagCouvreLeJetonCsrfSansLastModified() {
        MockHttpServletResponse reponse = new MockHttpServletResponse();
        Conditionnel.nonModifie(new ServletWebRequest(pageConnectee("jeton-a"), reponse),
                "\"annonce-42-7-html-p\"", Instant.parse("2026-11-21T14:03:00Z"), CacheControl.noCache());

        String etag = reponse.getHeader(HttpHeaders.ETAG);
        assertThat(etag).matches("\"annonce-42-7-html-p-c[0-9a-f]{8}\"");
        // La date ne reflète pas le renouvellement du jeton : seul l'ETag valide la page.
        assertThat(reponse.getHeader(HttpHeaders.LAST_MODIFIED)).isNull();
        // L'ETag désigne toujours la même version de la ressource pour If-Match.
        MockHttpServletRequest ecriture = new MockHttpServletRequest();
        ecriture.addHeader(HttpHeaders.IF_MATCH, etag);
        assertThat(Conditionnel.versionAttendue(ecriture, "annonce", 42L).versions()).containsExactly(7L);

        MockHttpServletRequest memeJeton = pageConnectee("jeton-a");
        memeJeton.addHeader(HttpHeaders.IF_NONE_MATCH, etag);
        assertThat(Conditionnel.nonModifie(new ServletWebRequest(memeJeton, new MockHttpServletResponse()),
                "\"annonce-42-7-html-p\"", null)).isTrue();

        // Jeton renouvelé (connexion, déconnexion) : la page en cache a des formulaires périmés.
        MockHttpServletRequest jetonRenouvele = pageConnectee("jeton-b");
        jetonRenouvele.addHeader(HttpHeaders.IF_NONE_MATCH, etag);
        assertThat(Conditionnel.nonModifie(new ServletWebRequest(jetonRenouvele, new MockHttpServletResponse()),
                "\"annonce-42-7-html-p\"", null)).isFalse();
    }

    @Test
    void actualiser_pageHtmlDUnUtilisateurConnecte_memeValidateurQueNonModifie() {
        MockHttpServletResponse premiere = new MockHttpServletResponse();
        Conditionnel.nonModifie(new ServletWebRequest(pageConnectee("jeton-a"), premiere), "W/\"abc\"", null);
        MockHttpServletResponse seconde = new MockHttpServletResponse();
        Conditionnel.actualiser(new ServletWebRequest(pageConnectee("jeton-a"), seconde), "W/\"abc\"",
                Instant.parse("2026-11-21T14:03:00Z"));

        assertThat(seconde.getHeader(HttpHeaders.ETAG)).matches("W/\"abc-c[0-9a-f]{8}\"")
                .isEqualTo(premiere.getHeader(HttpHeaders.ETAG));
        assertThat(seconde.getHeader(HttpHeaders.LAST_MODIFIED)).isNull();
    }

    @Test
    void nonModifie_representationSansJetonCsrf_validateursInchanges() {
        MockHttpServletRequest hal = pageConnectee("jeton-a");
        hal.setAttribute(HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE, Set.of(HAL, MediaType.APPLICATION_JSON));
        MockHttpServletRequest anonyme = pageConnectee("jeton-a");
        anonyme.setUserPrincipal(null);

        for (MockHttpServletRequest requete : List.of(hal, anonyme)) {
            MockHttpServletResponse reponse = new MockHttpServletResponse();
            Conditionnel.nonModifie(new ServletWebRequest(requete, reponse), "\"annonce-42-7-x\"",
                    Instant.parse("2026-11-21T14:03:00Z"));
            assertThat(reponse.getHeader(HttpHeaders.ETAG)).isEqualTo("\"annonce-42-7-x\"");
            assertThat(reponse.getHeader(HttpHeaders.LAST_MODIFIED)).isNotNull();
        }
    }
}
