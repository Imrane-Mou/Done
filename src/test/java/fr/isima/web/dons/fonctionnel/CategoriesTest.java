package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.Role;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Catégories : lecture publique de la hiérarchie (HAL, HTML), écriture réservée aux
 * administrateurs, invariants de la hiérarchie, classement et recherche des annonces,
 * recherches sauvegardées, validateurs HTTP.
 */
class CategoriesTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";
    private static final String HAL_FORMS = "application/prs.hal-forms+json";

    private Utilisateur marie;
    private Categorie maison;
    private Categorie meubles;
    private Categorie velo;

    @BeforeEach
    void preparer() {
        marie = fabrique.utilisateur("marie");
        fabrique.utilisateur("paul");
        fabrique.utilisateur("alice").ajouterRole(Role.ADMIN);
        fabrique.synchroniser();
        // Chargées après synchroniser() (qui vide le contexte de persistance) : gérées, parentes accessibles.
        maison = fabrique.categorie("Maison");
        meubles = fabrique.categorie("Meubles");
        velo = fabrique.categorie("Sport et vélo");
    }

    // ------------------------------------------------------------------ lecture

    @Test
    void liste_hal_hierarchieEnProfondeurEtLiens() throws Exception {
        Long enfance = fabrique.categorie("Enfance").getId();
        mvc.perform(get("/categories").accept(HAL))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("public")))
                .andExpect(header().exists(HttpHeaders.ETAG))
                .andExpect(jsonPath("$._embedded.categories", hasSize(28)))
                // Catégories principales par ordre alphabétique, chacune suivie de ses sous-catégories.
                .andExpect(jsonPath("$._embedded.categories[0].nom").value("Animaux"))
                .andExpect(jsonPath("$._embedded.categories[0].parentId").doesNotExist())
                .andExpect(jsonPath("$._embedded.categories[1].nom").value("Divers"))
                .andExpect(jsonPath("$._embedded.categories[2].nom").value("Enfance"))
                .andExpect(jsonPath("$._embedded.categories[3].nom").value("Puériculture"))
                .andExpect(jsonPath("$._embedded.categories[3].parentId").value(enfance))
                .andExpect(jsonPath("$._embedded.categories[4].nom").value("Vêtements enfant"))
                .andExpect(jsonPath("$._embedded.categories[5].nom").value("Jardin et bricolage"))
                .andExpect(jsonPath("$._embedded.categories[2]._links.annonces.href").value(
                        "http://localhost/annonces?categorie=" + enfance))
                .andExpect(jsonPath("$._embedded.categories[3]._links.parent.href").value(
                        "http://localhost/categories/" + enfance))
                .andExpect(jsonPath("$._embedded.categories[0].selectionnable").doesNotExist())
                .andExpect(jsonPath("$._links.self.href").value("http://localhost/categories"));
    }

    @Test
    void liste_affordanceDeCreation_pourLesSeulsAdministrateurs() throws Exception {
        mvc.perform(get("/categories").accept(HAL_FORMS).header(HttpHeaders.AUTHORIZATION, bearer("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._templates.default.method").value("POST"))
                .andExpect(jsonPath("$._embedded.categories[0]._templates.default.method").value("PUT"));
        mvc.perform(get("/categories").accept(HAL_FORMS).header(HttpHeaders.AUTHORIZATION, bearer("paul")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")))
                .andExpect(jsonPath("$._templates").doesNotExist());
    }

    @Test
    void detail_hal_etSousCategorie() throws Exception {
        mvc.perform(get("/categories/{id}", meubles.getId()).accept(HAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nom").value("Meubles"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.parentId").value(maison.getId()))
                .andExpect(jsonPath("$._links.parent.href").value("http://localhost/categories/" + maison.getId()))
                .andExpect(jsonPath("$._links.collection.href").value("http://localhost/categories"));
        mvc.perform(get("/categories/999999").accept(HAL)).andExpect(status().isNotFound());
    }

    @Test
    void html_listeEtRedirectionVersLesAnnonces() throws Exception {
        mvc.perform(get("/categories").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Catégories"), containsString("Meubles"),
                        containsString("/annonces?categorie=" + meubles.getId()))));
        mvc.perform(get("/categories/{id}", meubles.getId()).accept(MediaType.TEXT_HTML))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/annonces?categorie=" + meubles.getId()));
        mvc.perform(get("/categories/999999").accept(MediaType.TEXT_HTML)).andExpect(status().isNotFound());
    }

    @Test
    void liste_304PuisNouvelEtagApresUneModification() throws Exception {
        String etag = mvc.perform(get("/categories").accept(HAL)).andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        mvc.perform(get("/categories").accept(HAL).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());

        renommer(meubles, "Mobilier");

        mvc.perform(get("/categories").accept(HAL).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Mobilier")));
    }

    // ------------------------------------------------------------- création

    @Test
    void creer_administrateur201_utilisateur403_anonyme401() throws Exception {
        String corps = "{\"nom\":\"Instruments\",\"description\":\"Musique\",\"parent\":" + velo.getId() + "}";
        mvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content(corps)
                        .header(HttpHeaders.AUTHORIZATION, bearer("paul")))
                .andExpect(status().isForbidden());

        // « Sport et vélo » est une sous-catégorie : elle ne peut pas en avoir.
        mvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content(corps)
                        .header(HttpHeaders.AUTHORIZATION, bearer("alice")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("deux niveaux")));

        Long loisirs = fabrique.categorie("Loisirs").getId();
        mvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nom\":\"Instruments\",\"description\":\"Musique\",\"parent\":" + loisirs + "}")
                        .header(HttpHeaders.AUTHORIZATION, bearer("alice")))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, containsString("/categories/")))
                .andExpect(header().exists(HttpHeaders.ETAG))
                .andExpect(jsonPath("$.nom").value("Instruments"))
                .andExpect(jsonPath("$.parentId").value(loisirs))
                .andExpect(jsonPath("$.active").value(true));
        assertThat(fabrique.categorie("Instruments").getParent().getId()).isEqualTo(loisirs);
    }

    @Test
    void creer_nomDejaPrisSansDistinctionDeCasse_409_parenteInconnue_422_nomVide_400() throws Exception {
        mvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content("{\"nom\":\"meubles\"}")
                        .header(HttpHeaders.AUTHORIZATION, bearer("alice")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.champ").value("nom"));
        mvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nom\":\"Orpheline\",\"parent\":999999}")
                        .header(HttpHeaders.AUTHORIZATION, bearer("alice")))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content("{\"nom\":\" \"}")
                        .header(HttpHeaders.AUTHORIZATION, bearer("alice")))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------ remplacement

    @Test
    void remplacer_conditionnel_428_412_puis200() throws Exception {
        String url = "/categories/" + meubles.getId();
        String corps = "{\"nom\":\"Mobilier\",\"parent\":" + maison.getId() + "}";
        mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(corps)
                        .header(HttpHeaders.AUTHORIZATION, bearer("alice")))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(corps)
                        .header(HttpHeaders.AUTHORIZATION, bearer("alice"))
                        .header(HttpHeaders.IF_MATCH, "\"categorie-" + meubles.getId() + "-99-hal\""))
                .andExpect(status().isPreconditionFailed());

        String etag = etag(url, "alice");
        String nouvelEtag = mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(corps)
                        .accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("alice"))
                        .header(HttpHeaders.IF_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nom").value("Mobilier"))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(nouvelEtag).isNotEqualTo(etag);
        // Un utilisateur sans le rôle ADMIN : 403, même avec le bon ETag.
        mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(corps)
                        .header(HttpHeaders.AUTHORIZATION, bearer("paul")).header(HttpHeaders.IF_MATCH, "*"))
                .andExpect(status().isForbidden());
    }

    @Test
    void remplacer_hierarchieInterdite_422() throws Exception {
        // « Maison » a des sous-catégories : elle reste une catégorie principale.
        mvc.perform(put("/categories/{id}", maison.getId()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nom\":\"Maison\",\"parent\":" + fabrique.categorie("Loisirs").getId() + "}")
                        .header(HttpHeaders.AUTHORIZATION, bearer("alice")).header(HttpHeaders.IF_MATCH, "*"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("sous-catégories")));
        // Sa propre parente.
        Long divers = Categorie.ID_PAR_DEFAUT;
        mvc.perform(put("/categories/{id}", divers).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nom\":\"Divers\",\"parent\":" + divers + "}")
                        .header(HttpHeaders.AUTHORIZATION, bearer("alice")).header(HttpHeaders.IF_MATCH, "*"))
                .andExpect(status().isUnprocessableEntity());
        // Sous une sous-catégorie.
        mvc.perform(put("/categories/{id}", divers).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nom\":\"Divers\",\"parent\":" + meubles.getId() + "}")
                        .header(HttpHeaders.AUTHORIZATION, bearer("alice")).header(HttpHeaders.IF_MATCH, "*"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(put("/categories/999999").contentType(MediaType.APPLICATION_JSON).content("{\"nom\":\"Rien\"}")
                        .header(HttpHeaders.AUTHORIZATION, bearer("alice")).header(HttpHeaders.IF_MATCH, "*"))
                .andExpect(status().isNotFound());
    }

    // --------------------------------------------------- annonces et catégories

    @Test
    void annonce_creeeDansUneCategorie_lienEtIdentifiant() throws Exception {
        mvc.perform(post("/annonces").contentType(MediaType.APPLICATION_JSON).accept(HAL)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .content(annonceJson(meubles.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.categorieId").value(meubles.getId()))
                .andExpect(jsonPath("$._links.categorie.href").value("http://localhost/categories/" + meubles.getId()));
        // Sans catégorie : « Divers ».
        mvc.perform(post("/annonces").contentType(MediaType.APPLICATION_JSON).accept(HAL)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")).content(annonceJson(null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.categorieId").value(Categorie.ID_PAR_DEFAUT));
        mvc.perform(post("/annonces").contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")).content(annonceJson(999999L)))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void annonce_categorieFermee_refuseeALaCreation_conserveeParLesAnnoncesExistantes() throws Exception {
        Annonce table = fabrique.annonce(marie).titre("Table basse").categorie(meubles).enregistrer();
        fabrique.synchroniser();
        mvc.perform(put("/categories/{id}", meubles.getId()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nom\":\"Meubles\",\"parent\":" + maison.getId() + ",\"active\":false}")
                        .header(HttpHeaders.AUTHORIZATION, bearer("alice")).header(HttpHeaders.IF_MATCH, "*"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mvc.perform(post("/annonces").contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")).content(annonceJson(meubles.getId())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(containsString("n'accueille plus")));
        // L'annonce existante garde sa catégorie, et peut être modifiée sans en changer.
        mvc.perform(put("/annonces/{id}", table.getId()).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, bearer("marie")).header(HttpHeaders.IF_MATCH, "*")
                        .content(annonceJson(meubles.getId()).replace("Lampe de chevet", "Table basse en chêne")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categorieId").value(meubles.getId()));
    }

    @Test
    void recherche_categoriePrincipaleIncluantSesSousCategories() throws Exception {
        fabrique.annonce(marie).titre("Armoire").categorie(meubles).statut(StatutAnnonce.PUBLIEE).enregistrer();
        fabrique.annonce(marie).titre("Nappe").categorie(maison).statut(StatutAnnonce.PUBLIEE).enregistrer();
        fabrique.annonce(marie).titre("Vélo de course").categorie(velo).statut(StatutAnnonce.PUBLIEE).enregistrer();
        fabrique.synchroniser();

        mvc.perform(get("/annonces").accept(HAL).param("categorie", maison.getId().toString()))
                .andExpect(jsonPath("$._embedded.annonces", hasSize(2)))
                .andExpect(jsonPath("$._embedded.annonces[*].titre",
                        org.hamcrest.Matchers.containsInAnyOrder("Armoire", "Nappe")));
        mvc.perform(get("/annonces").accept(HAL).param("categorie", meubles.getId().toString()))
                .andExpect(jsonPath("$._embedded.annonces", hasSize(1)))
                .andExpect(jsonPath("$._embedded.annonces[0].titre").value("Armoire"));
        // Le filtre est proposé par la page HTML, avec la catégorie choisie présélectionnée.
        mvc.perform(get("/annonces").accept(MediaType.TEXT_HTML).param("categorie", meubles.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Toutes les catégories"),
                        containsString("selected=\"selected\">Meubles</option>"),
                        containsString("Armoire"),
                        not(containsString("Nappe")))));
    }

    @Test
    void annonceHtml_nomDeLaCategorie_etNouvelEtagQuandElleEstRenommee() throws Exception {
        Annonce table = fabrique.annonce(marie).titre("Table basse").categorie(meubles)
                .statut(StatutAnnonce.PUBLIEE).enregistrer();
        fabrique.synchroniser();
        MvcResult premiere = mvc.perform(get("/annonces/{id}", table.getId()).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(">Meubles</a>")))
                .andReturn();
        String etag = premiere.getResponse().getHeader(HttpHeaders.ETAG);
        mvc.perform(get("/annonces/{id}", table.getId()).accept(MediaType.TEXT_HTML)
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());

        renommer(meubles, "Mobilier");

        mvc.perform(get("/annonces/{id}", table.getId()).accept(MediaType.TEXT_HTML)
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(">Mobilier</a>")));
    }

    @Test
    void formulaireHtml_categoriesOuvertesEtCategorieParDefaut() throws Exception {
        mvc.perform(get("/annonces/nouvelle").accept(MediaType.TEXT_HTML).cookie(cookie("marie")))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("<optgroup label=\"Maison\">"),
                        containsString("selected=\"selected\">Divers</option>"))));
    }

    @Test
    void formulaireHtml_creationDansUneSousCategorie() throws Exception {
        String location = mvc.perform(post("/annonces").with(Csrf.jeton()).cookie(cookie("marie"))
                        .accept(MediaType.TEXT_HTML).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("titre", "Lampe de chevet").param("description", "Lampe en laiton, ampoule fournie")
                        .param("etat", "BON_ETAT").param("codePostal", "63000").param("ville", "Clermont-Ferrand")
                        .param("modeRemise", "MAIN_PROPRE").param("categorie", meubles.getId().toString()))
                .andExpect(status().isSeeOther())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        String url = location.substring(0, location.indexOf('?'));
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(jsonPath("$.categorieId").value(meubles.getId()));
        mvc.perform(get(url + "/editer").accept(MediaType.TEXT_HTML).cookie(cookie("marie")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("selected=\"selected\">Meubles</option>")));
    }

    // ---------------------------------------------------- recherches sauvegardées

    @Test
    void rechercheSauvegardee_avecCategorie_resumeEtLienDeResultats() throws Exception {
        mvc.perform(post("/moi/recherches").contentType(MediaType.APPLICATION_JSON).accept(HAL)
                        .header(HttpHeaders.AUTHORIZATION, bearer("paul"))
                        .content("{\"nom\":\"Meubles à Riom\",\"categorie\":" + meubles.getId() + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.categorie").value(meubles.getId()))
                .andExpect(jsonPath("$._links.annonces.href").value(
                        "http://localhost/annonces?categorie=" + meubles.getId()));
        mvc.perform(get("/moi/recherches").accept(MediaType.TEXT_HTML).cookie(cookie("paul")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("catégorie : Meubles")));
        mvc.perform(post("/moi/recherches").contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.AUTHORIZATION, bearer("paul"))
                        .content("{\"nom\":\"Inconnue\",\"categorie\":999999}"))
                .andExpect(status().isUnprocessableEntity());
    }

    // ---------------------------------------------------------------- interne

    private Cookie cookie(String pseudo) {
        return new Cookie("jeton", jetonPour(pseudo));
    }

    private void renommer(Categorie categorie, String nom) throws Exception {
        String parent = categorie.getParent() == null ? "null" : categorie.getParent().getId().toString();
        mvc.perform(put("/categories/{id}", categorie.getId()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nom\":\"" + nom + "\",\"parent\":" + parent + "}")
                        .header(HttpHeaders.AUTHORIZATION, bearer("alice")).header(HttpHeaders.IF_MATCH, "*"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nom").value(nom));
    }

    private static String annonceJson(Long categorie) {
        return "{\"titre\":\"Lampe de chevet\",\"description\":\"Lampe en laiton, ampoule fournie\","
               + "\"etat\":\"BON_ETAT\",\"codePostal\":\"63000\",\"ville\":\"Clermont-Ferrand\","
               + "\"modeRemise\":\"MAIN_PROPRE\"" + (categorie == null ? "" : ",\"categorie\":" + categorie) + "}";
    }
}
