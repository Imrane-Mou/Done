package fr.isima.web.dons.fonctionnel;

import com.jayway.jsonpath.JsonPath;
import fr.isima.web.dons.domaine.Role;
import fr.isima.web.dons.web.support.EmpreinteDeploiement;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Point d'entrée hypermédia {@code GET /} et CURIE de documentation. */
class RacineTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";
    private static final String HAL_FORMS = "application/prs.hal-forms+json";

    @BeforeEach
    void preparer() {
        fabrique.utilisateur("marie");
    }

    @Test
    void racineAnonyme_liensPublicsGabaritEtCurie() throws Exception {
        mvc.perform(get("/").accept(HAL))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(HAL))
                .andExpect(jsonPath("$.nom").value("Plateforme de dons"))
                .andExpect(jsonPath("$.utilisateur").doesNotExist())
                .andExpect(jsonPath("$._links.self.href").value("http://localhost/"))
                .andExpect(jsonPath("$._links.annonces.href").value("http://localhost/annonces"))
                .andExpect(jsonPath("$._links.lots.href").value("http://localhost/lots"))
                .andExpect(jsonPath("$._links.mots-cles.href").value("http://localhost/mots-cles"))
                .andExpect(jsonPath("$._links.zones.href").value("http://localhost/zones"))
                .andExpect(jsonPath("$._links.inscription.href").value("http://localhost/utilisateurs"))
                .andExpect(jsonPath("$._links.jetons.href").value("http://localhost/jetons"))
                .andExpect(jsonPath("$._links.recherche.templated").value(true))
                .andExpect(jsonPath("$._links.recherche.href",
                        allOf(containsString("/annonces{?texte,categorie,departement,codePostal,etats,motsCles"), containsString("tri}"))))
                .andExpect(jsonPath("$._links.curies[0].name").value("dons"))
                .andExpect(jsonPath("$._links.curies[0].href", endsWith("/documentation/{rel}")))
                .andExpect(jsonPath("$._links.curies[0].templated").value(true))
                .andExpect(jsonPath("$._links.moi").doesNotExist())
                // Politique nommée PUBLIC_COURT, comme toute lecture publique anonyme.
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL,
                        allOf(containsString("public"), containsString("max-age=30"), containsString("must-revalidate"))));
    }

    @Test
    void racineAnonyme_affordancesInscriptionEtConnexion() throws Exception {
        mvc.perform(get("/").accept(HAL_FORMS))
                .andExpect(jsonPath("$._templates.*.method", hasItems("POST")))
                .andExpect(jsonPath("$._templates.*.target",
                        hasItems("http://localhost/utilisateurs", "http://localhost/jetons")))
                .andExpect(jsonPath("$._templates.*.properties[*].name", hasItems("pseudo", "motDePasse", "email")))
                .andExpect(jsonPath("$._templates.*.properties[?(@.name == 'motDePasse')].readOnly",
                        not(hasItem(true))));
    }

    @Test
    void racineAuthentifiee_espacePersonnelEtCreation() throws Exception {
        mvc.perform(get("/").accept(HAL_FORMS).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.utilisateur").value("marie"))
                .andExpect(jsonPath("$._links.moi.href").value("http://localhost/moi"))
                .andExpect(jsonPath("$._links.mes-favoris.href").value("http://localhost/moi/favoris"))
                .andExpect(jsonPath("$._links.mes-recherches.href").value("http://localhost/moi/recherches"))
                .andExpect(jsonPath("$._links.mes-notifications.href").value("http://localhost/moi/notifications"))
                .andExpect(jsonPath("$._links.mes-conversations.href").value("http://localhost/conversations"))
                .andExpect(jsonPath("$._links.inscription").doesNotExist())
                .andExpect(jsonPath("$._templates.default.method").value("POST"))
                .andExpect(jsonPath("$._templates.default.target").value("http://localhost/annonces"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")));
    }

    @Test
    void racine_conditionnelle() throws Exception {
        String etag = mvc.perform(get("/").accept(HAL)).andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        mvc.perform(get("/").accept(HAL).header(HttpHeaders.IF_NONE_MATCH, etag)).andExpect(status().isNotModified());
    }

    /**
     * Les liens et affordances de la racine sont produits par le code : un déploiement
     * qui les change doit changer l'ETag, sinon un client garderait l'ancien point d'entrée.
     */
    @Test
    void racine_etagCouvreLeDeploiement() throws Exception {
        String etag = mvc.perform(get("/").accept(HAL)).andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(etag).endsWith("-" + EmpreinteDeploiement.valeur() + "\"");

        mvc.perform(get("/").accept(HAL).header(HttpHeaders.IF_NONE_MATCH, "\"racine-hal\""))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, etag));
    }

    /** La file de modération n'est proposée qu'aux administrateurs : le rôle entre dans l'ETag. */
    @Test
    void racineAdministrateur_fileDeModeration_etagSelonLeRole() throws Exception {
        String avant = mvc.perform(get("/").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(jsonPath("$._links.signalements").doesNotExist())
                .andExpect(jsonPath("$._links.signalement-membre.templated").value(true))
                .andReturn().getResponse().getHeader(HttpHeaders.ETAG);

        depotUtilisateur.findByPseudo("marie").orElseThrow().ajouterRole(Role.ADMIN);
        mvc.perform(get("/").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .header(HttpHeaders.IF_NONE_MATCH, avant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._links.signalements.href").value("http://localhost/signalements"));
    }

    @Test
    void racine_htmlResteLaPageDAccueil() throws Exception {
        mvc.perform(get("/").accept(MediaType.TEXT_HTML))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("Dernières annonces")));
    }

    @Test
    void curie_presentSurLesAutresRepresentations() throws Exception {
        Long id = fabrique.annonce(depotUtilisateur.findByPseudo("marie").orElseThrow()).enregistrer().getId();
        fabrique.synchroniser();
        mvc.perform(get("/annonces/" + id).accept(HAL))
                .andExpect(jsonPath("$._links.curies[0].name").value("dons"));
        mvc.perform(get("/annonces").accept(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$._links.curies[0].href", endsWith("/documentation/{rel}")));
    }

    @Test
    void chaqueRelationDeLaRacine_documentee() throws Exception {
        String racine = mvc.perform(get("/").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andReturn().getResponse().getContentAsString();
        Map<String, Object> liens = JsonPath.read(racine, "$._links");
        for (String rel : liens.keySet()) {
            if (rel.equals("self") || rel.equals("curies")) {
                continue;
            }
            mvc.perform(get("/documentation/" + rel).accept(MediaType.TEXT_HTML))
                    .andExpect(status().isOk());
        }
        assertThat(liens).containsKeys("annonces", "recherche", "moi");
    }
}
