package fr.isima.web.dons.fonctionnel;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Couplage faible par l'hypermédia : un client qui ne connaît <b>que</b> {@code /}
 * et le vocabulaire des relations s'authentifie, crée, modifie puis retire une
 * annonce en suivant uniquement les liens et les affordances HAL-FORMS. Aucune URL
 * n'est écrite en dur dans ce test (hormis le point d'entrée), ni aucune règle
 * d'autorisation : les écritures possibles sont celles que le serveur annonce.
 */
class HypermediaTest extends TestFonctionnelBase {

    private static final String HAL_FORMS = "application/prs.hal-forms+json";
    private static final String POINT_D_ENTREE = "/";

    @BeforeEach
    void preparer() {
        fabrique.utilisateur("marie");
    }

    private MockHttpServletResponse executer(HttpMethod methode, String href, String jeton, String corps,
                                             Map<String, String> entetes) throws Exception {
        var requete = request(methode, href.replace("http://localhost", "")).accept(HAL_FORMS);
        if (jeton != null) {
            requete.header(HttpHeaders.AUTHORIZATION, jeton);
        }
        entetes.forEach(requete::header);
        if (corps != null) {
            requete.contentType("application/json").content(corps);
        }
        return mvc.perform(requete).andReturn().getResponse();
    }

    private DocumentContext lire(String href, String jeton) throws Exception {
        MockHttpServletResponse reponse = executer(HttpMethod.GET, href, jeton, null, Map.of());
        assertThat(reponse.getStatus()).isEqualTo(200);
        return JsonPath.parse(reponse.getContentAsString());
    }

    /** Corps JSON construit à partir des propriétés annoncées par le gabarit (valeurs par nom). */
    private static String remplir(DocumentContext document, String gabarit, Function<Map<String, Object>, Object> valeur) {
        List<Map<String, Object>> proprietes = document.read("$._templates." + gabarit + ".properties");
        Map<String, Object> corps = new LinkedHashMap<>();
        for (Map<String, Object> propriete : proprietes) {
            Object v = valeur.apply(propriete);
            if (v != null) {
                corps.put((String) propriete.get("name"), v);
            }
        }
        return JsonPath.parse(corps).jsonString();
    }

    private static String cible(DocumentContext document, String gabarit) {
        Map<String, Object> modele = document.read("$._templates." + gabarit);
        return modele.containsKey("target") ? (String) modele.get("target") : document.read("$._links.self.href");
    }

    /** Nom du gabarit dont les propriétés contiennent {@code requise} mais pas {@code exclue}. */
    private static String gabaritDemandant(DocumentContext document, String requise, String exclue) {
        Map<String, Map<String, Object>> gabarits = document.read("$._templates");
        return gabarits.entrySet().stream()
                .filter(g -> {
                    List<String> noms = JsonPath.parse(g.getValue()).read("$.properties[*].name");
                    return noms.contains(requise) && !noms.contains(exclue);
                })
                .map(Map.Entry::getKey).findFirst().orElseThrow();
    }

    private static Object valeurPour(Map<String, Object> propriete) {
        String nom = (String) propriete.get("name");
        if (propriete.get("options") instanceof Map<?, ?> options && options.get("inline") instanceof List<?> choix) {
            return nom.equals("statut") ? "PUBLIEE" : choix.getFirst();
        }
        return switch (nom) {
            case "titre" -> "Lampe de chevet";
            case "description" -> "Lampe de chevet en laiton, abat-jour en lin";
            case "codePostal" -> "63000";
            case "ville" -> "Clermont-Ferrand";
            case "motsCles" -> List.of("luminaire");
            default -> null;
        };
    }

    @Test
    void clientGuideParLHypermedia_seulementDepuisLaRacine() throws Exception {
        // 1. Découverte : la racine annonce la relation « jetons » et la forme de la requête de connexion.
        DocumentContext racine = lire(POINT_D_ENTREE, null);
        String gabaritConnexion = gabaritDemandant(racine, "motDePasse", "email");
        String connexion = remplir(racine, gabaritConnexion,
                p -> p.get("name").equals("pseudo") ? "marie" : p.get("name").equals("motDePasse") ? "motdepasse" : null);
        MockHttpServletResponse jeton = executer(HttpMethod.valueOf(racine.read("$._templates." + gabaritConnexion + ".method")),
                cible(racine, gabaritConnexion), null, connexion, Map.of());
        assertThat(jeton.getStatus()).isEqualTo(201);
        String bearer = "Bearer " + JsonPath.read(jeton.getContentAsString(), "$.jeton");

        // 2. Authentifié, la racine propose de créer une annonce (affordance de la collection « annonces »).
        DocumentContext racineConnectee = lire(POINT_D_ENTREE, bearer);
        assertThat(racineConnectee.<String>read("$._templates.default.method")).isEqualTo("POST");
        MockHttpServletResponse creation = executer(HttpMethod.POST, cible(racineConnectee, "default"), bearer,
                remplir(racineConnectee, "default", HypermediaTest::valeurPour), Map.of());
        assertThat(creation.getStatus()).isEqualTo(201);

        // 3. La nouvelle ressource annonce ses propres écritures, réservées à son donneur.
        String annonce = creation.getHeader(HttpHeaders.LOCATION);
        MockHttpServletResponse lecture = executer(HttpMethod.GET, annonce, bearer, null, Map.of());
        DocumentContext detail = JsonPath.parse(lecture.getContentAsString());
        assertThat(detail.<String>read("$.statut")).isEqualTo("PUBLIEE");
        assertThat(detail.<String>read("$._templates.default.method")).isEqualTo("PUT");

        // 4. Modification partielle via l'affordance annoncée, conditionnée par l'ETag reçu.
        MockHttpServletResponse modification = executer(
                HttpMethod.valueOf(detail.read("$._templates.modifierPartiellement.method")),
                cible(detail, "modifierPartiellement"), bearer, "{\"statut\":\"RESERVEE\"}",
                Map.of(HttpHeaders.IF_MATCH, lecture.getHeader(HttpHeaders.ETAG)));
        assertThat(modification.getStatus()).isEqualTo(200);
        DocumentContext modifiee = JsonPath.parse(modification.getContentAsString());
        assertThat(modifiee.<String>read("$.statut")).isEqualTo("RESERVEE");

        // 5. Retrait via l'affordance « supprimer », avec le nouvel ETag renvoyé par l'écriture.
        MockHttpServletResponse retrait = executer(HttpMethod.valueOf(modifiee.read("$._templates.supprimer.method")),
                cible(modifiee, "supprimer"), bearer, null, Map.of(HttpHeaders.IF_MATCH, modification.getHeader(HttpHeaders.ETAG)));
        assertThat(retrait.getStatus()).isEqualTo(204);

        // 6. Un anonyme ne se voit proposer aucune écriture sur cette ressource.
        DocumentContext racineAnonyme = lire(POINT_D_ENTREE, null);
        assertThat(racineAnonyme.<Map<String, Object>>read("$._links")).containsKey("annonces");
        assertThat(mvc.perform(get(annonce.replace("http://localhost", "")).accept(HAL_FORMS))
                .andReturn().getResponse().getStatus()).as("annonce retirée : invisible").isEqualTo(404);
    }
}
