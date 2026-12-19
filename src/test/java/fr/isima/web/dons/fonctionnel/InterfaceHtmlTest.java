package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.web.support.EmpreinteDeploiement;
import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.depot.DepotAnnonce;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Parcours HTML de bout en bout : cookie de jeton, CSRF, _method, _etag, 303. */
class InterfaceHtmlTest extends TestFonctionnelBase {

    @Autowired
    private DepotAnnonce depotAnnonce;

    private Utilisateur marie;

    @BeforeEach
    void preparer() {
        marie = fabrique.utilisateur("marie");
        fabrique.annonce(marie).titre("Vélo de ville").motsCles("velo").enregistrer();
        fabrique.synchroniser();
    }

    private Cookie cookie(String pseudo) {
        return new Cookie("jeton", jetonPour(pseudo));
    }

    @Test
    void accueil_sansAccept_htmlParDefaut() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(allOf(containsString("Dernières annonces"), containsString("Vélo de ville"),
                        containsString("S'inscrire"))))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL,
                        allOf(containsString("public"), containsString("max-age=30"), containsString("must-revalidate"))));
    }

    @Test
    void accueil_authentifie_navigationPersonnaliseeEtCachePrive() throws Exception {
        mvc.perform(get("/").accept(MediaType.TEXT_HTML).cookie(cookie("marie")))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Se déconnecter"), containsString("marie"))))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")));
    }

    /**
     * Carte d'objet entièrement cliquable : son unique lien (le titre) est étendu à
     * toute la carte en CSS. Cela suppose qu'elle ne contienne aucun autre élément
     * interactif, qui serait recouvert ; les cartes de recherche (avec boutons) en sont exclues.
     */
    @Test
    void carteDObjet_cliquableEnEntier_unSeulLienVersLAnnonce() throws Exception {
        String page = mvc.perform(get("/annonces").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String carte = page.replaceAll("(?s).*(<article class=\"carte carte-cliquable\">.*?</article>).*", "$1");
        assertThat(carte).startsWith("<article").contains("Vélo de ville");
        Long id = depotAnnonce.findAll().getFirst().getId();
        assertThat(carte.split("<a ", -1)).hasSize(2);
        assertThat(carte).contains("href=\"/annonces/" + id + "\"").doesNotContain("<button", "<form");

        fabrique.recherche(marie, "Vélos", new fr.isima.web.dons.domaine.CritereRecherche());
        mvc.perform(get("/moi/recherches").accept(MediaType.TEXT_HTML).cookie(cookie("marie")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("carte-cliquable"))));
    }

    @Test
    void feuilleDeStyle_urlVersionneeEtCacheLong() throws Exception {
        String page = mvc.perform(get("/annonces").accept(MediaType.TEXT_HTML))
                .andReturn().getResponse().getContentAsString();
        String css = page.replaceAll("(?s).*href=\"(/css/style-[0-9a-f]+\\.css)\".*", "$1");
        assertThat(css).startsWith("/css/style-");

        mvc.perform(get(css))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("max-age=31536000")))
                // Identique pour tous : pas de Vary sur l'identité de l'appelant (cache partagé efficace)
                .andExpect(header().stringValues(HttpHeaders.VARY,
                        org.hamcrest.Matchers.everyItem(not(containsString("Cookie")))));
    }

    @Test
    void basculeDeTheme_boutonEtScriptPublicsEtVersionnes() throws Exception {
        String page = mvc.perform(get("/annonces").accept(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("id=\"bascule-theme\"")))
                .andReturn().getResponse().getContentAsString();
        String js = page.replaceAll("(?s).*src=\"(/js/theme-[0-9a-f]+\\.js)\".*", "$1");
        assertThat(js).startsWith("/js/theme-");

        // Public (même sans jeton) et cacheable longtemps, comme la feuille de style.
        mvc.perform(get(js))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("max-age=31536000")))
                .andExpect(content().string(containsString("localStorage")));
    }

    @Test
    void detail_html_conditionnel304() throws Exception {
        Long id = depotAnnonce.findAll().getFirst().getId();
        MvcResult premiere = mvc.perform(get("/annonces/" + id).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"annonce-" + id + "-0-html-c0-" + EmpreinteDeploiement.valeur() + "\""))
                .andReturn();

        mvc.perform(get("/annonces/" + id).accept(MediaType.TEXT_HTML)
                        .header(HttpHeaders.IF_NONE_MATCH, premiere.getResponse().getHeader(HttpHeaders.ETAG)))
                .andExpect(status().isNotModified());
    }

    /**
     * La page d'un utilisateur connecté contient le jeton CSRF (formulaire de déconnexion de
     * la barre de navigation, actions). Il est renouvelé à la connexion et à la déconnexion :
     * un {@code 304} ferait alors réafficher des formulaires refusés à l'envoi ({@code 403}).
     */
    @Test
    void pageConnectee_jetonCsrfRenouvele_200AvecLeNouveauJetonEtNon304() throws Exception {
        String url = "/annonces/" + depotAnnonce.findAll().getFirst().getId();
        Cookie avant = new Cookie(Csrf.COOKIE, "jeton-csrf-avant-deconnexion");
        String etag = mvc.perform(get(url).accept(MediaType.TEXT_HTML).cookie(cookie("marie"), avant))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("value=\"jeton-csrf-avant-deconnexion\"")))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);

        // Même jeton : la page en cache reste valable.
        mvc.perform(get(url).accept(MediaType.TEXT_HTML).cookie(cookie("marie"), avant)
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());

        // Déconnexion puis reconnexion : nouveau jeton, la page doit être renvoyée.
        Cookie apres = new Cookie(Csrf.COOKIE, "jeton-csrf-apres-reconnexion");
        mvc.perform(get(url).accept(MediaType.TEXT_HTML).cookie(cookie("marie"), apres)
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, not(etag)))
                .andExpect(content().string(allOf(containsString("value=\"jeton-csrf-apres-reconnexion\""),
                        not(containsString("jeton-csrf-avant-deconnexion")))));

        // Cookie CSRF expiré : un nouveau jeton est émis, avec une nouvelle page.
        MvcResult sansCookie = mvc.perform(get(url).accept(MediaType.TEXT_HTML).cookie(cookie("marie"))
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(sansCookie.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .anySatisfy(c -> assertThat(c).startsWith(Csrf.COOKIE + "=").doesNotStartWith(Csrf.COOKIE + "=;"));
    }

    @Test
    void creationEditionStatutRetrait_parFormulaires() throws Exception {
        // Création (publication immédiate)
        String location = mvc.perform(post("/annonces").with(Csrf.jeton()).cookie(cookie("marie")).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("titre", "Table basse en chêne").param("description", "Plateau massif, quelques rayures")
                        .param("etat", "BON_ETAT").param("codePostal", "63000").param("ville", "Clermont-Ferrand")
                        .param("modeRemise", "MAIN_PROPRE").param("motsCles", "meuble, salon").param("statut", "PUBLIEE"))
                .andExpect(status().isSeeOther())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        assertThat(location).matches("/annonces/\\d+\\?message=annonce-publiee");
        String url = location.substring(0, location.indexOf('?'));

        // Page de l'annonce : le message de confirmation est traduit, l'ETag est embarqué
        String page = mvc.perform(get(location).accept(MediaType.TEXT_HTML).cookie(cookie("marie")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Votre annonce est publiée.")))
                .andReturn().getResponse().getContentAsString();
        String etag = page.replaceAll("(?s).*name=\"_etag\" value=\"([^\"]+)\".*", "$1").replace("&quot;", "\"");
        assertThat(etag).endsWith("-html-c0-p-" + EmpreinteDeploiement.valeur() + "\"");

        // Édition avec _method=PUT et _etag
        mvc.perform(post(url).with(Csrf.jeton()).cookie(cookie("marie")).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("_method", "PUT").param("_etag", etag)
                        .param("titre", "Table basse en chêne massif").param("description", "Plateau massif, quelques rayures")
                        .param("etat", "BON_ETAT").param("codePostal", "63000").param("ville", "Clermont-Ferrand")
                        .param("modeRemise", "MAIN_PROPRE").param("motsCles", "meuble"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, url + "?message=annonce-modifiee"));

        // Le même formulaire renvoyé avec l'ancien ETag est refusé : la modification aurait été perdue
        mvc.perform(post(url).with(Csrf.jeton()).cookie(cookie("marie")).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("_method", "PATCH").param("_etag", etag).param("statut", "RESERVEE"))
                .andExpect(status().isPreconditionFailed());

        Annonce enBase = depotAnnonce.findById(Long.valueOf(url.substring(url.lastIndexOf('/') + 1))).orElseThrow();
        assertThat(enBase.getTitre()).isEqualTo("Table basse en chêne massif");
        assertThat(enBase.getStatut()).isEqualTo(StatutAnnonce.PUBLIEE);
    }

    @Test
    void retrait_parFormulaireDelete() throws Exception {
        Annonce annonce = depotAnnonce.findAll().getFirst();
        String url = "/annonces/" + annonce.getId();

        mvc.perform(post(url).with(Csrf.jeton()).cookie(cookie("marie")).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("_method", "DELETE").param("_etag", "\"annonce-" + annonce.getId() + "-0-html-p\""))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "/annonces?donneur=moi&message=annonce-retiree"));
        assertThat(depotAnnonce.findById(annonce.getId()).orElseThrow().getStatut()).isEqualTo(StatutAnnonce.RETIREE);
    }

    @Test
    void mesAnnonces_html() throws Exception {
        fabrique.annonce(marie).titre("Brouillon visible de moi seule").statut(StatutAnnonce.BROUILLON).enregistrer();
        fabrique.synchroniser();

        mvc.perform(get("/annonces").queryParam("donneur", "moi").accept(MediaType.TEXT_HTML).cookie(cookie("marie")))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Mes annonces"), containsString("Brouillon visible de moi seule"))));
        mvc.perform(get("/annonces").accept(MediaType.TEXT_HTML))
                .andExpect(content().string(not(containsString("Brouillon visible de moi seule"))));
    }

    @Test
    void inscription_formulaire_303PuisConnexion() throws Exception {
        mvc.perform(get("/inscription").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Créer un compte")));

        mvc.perform(post("/utilisateurs").with(Csrf.jeton()).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("pseudo", "Lucie").param("email", "lucie@exemple.fr")
                        .param("motDePasse", "un-mot-de-passe").param("nomAffichage", "Lucie B."))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "/connexion?message=inscription-reussie"));

        mvc.perform(get("/connexion").queryParam("message", "inscription-reussie").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Votre compte est créé")));
        assertThat(depotUtilisateur.findByPseudo("lucie")).isPresent();
    }

    @Test
    void inscription_pseudoPris_409ReaffichageAvecMessage() throws Exception {
        mvc.perform(post("/utilisateurs").with(Csrf.jeton()).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("pseudo", "marie").param("email", "autre@exemple.fr")
                        .param("motDePasse", "un-mot-de-passe").param("nomAffichage", "Autre Marie"))
                .andExpect(status().isConflict())
                .andExpect(content().string(allOf(containsString("déjà utilisé"), not(containsString("un-mot-de-passe")))));
    }

    @Test
    void connexion_pageAvecRetourEtErreur() throws Exception {
        mvc.perform(get("/connexion").queryParam("retour", "/annonces/nouvelle").queryParam("erreur", "identifiants")
                        .accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Pseudo ou mot de passe incorrect"),
                        containsString("value=\"/annonces/nouvelle\""))))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
    }

    @Test
    void messageInconnu_ignore() throws Exception {
        mvc.perform(get("/").queryParam("message", "<script>alert(1)</script>").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("<script>alert"))));
    }

    @Test
    void profil_html() throws Exception {
        mvc.perform(get("/utilisateurs/marie").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Compte marie"), containsString("Vélo de ville"))));
    }

    @Test
    void pageHtml_neCreeNiSessionNiCookieCsrfPourUnAnonyme() throws Exception {
        MvcResult resultat = mvc.perform(get("/annonces").accept(MediaType.TEXT_HTML)).andReturn();
        assertThat(resultat.getRequest().getSession(false)).isNull();
        assertThat(resultat.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();
    }

    @Test
    void pageHtmlAuthentifiee_jetonCsrfDansUnCookieEtNonEnSession() throws Exception {
        MvcResult resultat = mvc.perform(get("/annonces").accept(MediaType.TEXT_HTML).cookie(cookie("marie"))).andReturn();
        assertThat(resultat.getRequest().getSession(false)).isNull();
        assertThat(resultat.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .anySatisfy(c -> assertThat(c).startsWith("XSRF-TOKEN="));
        assertThat(resultat.getResponse().getContentAsString()).contains("name=\"_csrf\"");
    }

    @Test
    void formulaireConnexion_reussi_cookiePuisPageMoi() throws Exception {
        mvc.perform(post("/jetons").with(Csrf.jeton()).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("pseudo", "marie").param("motDePasse", "motdepasse").param("retour", "/annonces"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/annonces"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, startsWith("jeton=")));
    }
}
