package fr.isima.web.dons.unitaire;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import fr.isima.web.dons.client.Annonce;
import fr.isima.web.dons.client.ClientDons;
import fr.isima.web.dons.client.ErreurApi;
import fr.isima.web.dons.client.ModeleUri;
import fr.isima.web.dons.client.PageAnnonces;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Le client ne connaît que l'adresse racine : il découvre les autres URL par les liens
 * du serveur. Le serveur factice utilise des chemins volontairement inhabituels
 * ({@code /api/objets}) pour prouver que rien n'est écrit en dur.
 */
class ClientDonsTest {

    private static final String HAL = "application/hal+json";

    private static final String RACINE = """
            {"nom":"Plateforme de dons","_links":{
              "self":{"href":"%URL%/"},
              "recherche":{"href":"%URL%/api/objets{?texte,departement,motsCles,page,size}","templated":true}}}
            """;

    private static final String DEUX_ANNONCES = """
            {"_embedded":{"annonces":[
              {"id":26,"titre":"Arbre à chat","etat":"USAGE","statut":"PUBLIEE",
               "zone":{"codePostal":"75011","ville":"Paris","departement":"75"},
               "motsCles":["animaux"],"donneurPseudo":"karim"},
              {"id":12,"titre":"Vélo de ville","etat":"A_REPARER","statut":"PUBLIEE",
               "zone":{"codePostal":"63000","ville":"Clermont-Ferrand","departement":"63"},
               "motsCles":["velo","transport"],"donneurPseudo":"marie"}]},
             "page":{"size":20,"totalElements":2,"totalPages":1,"number":0}}
            """;

    private ServeurFactice serveur;
    private ClientDons client;

    @BeforeEach
    void preparer() {
        serveur = new ServeurFactice();
        client = new ClientDons(URI.create(serveur.url() + "/"));
    }

    @AfterEach
    void arreter() {
        serveur.close();
    }

    @Test
    void recherche_suitLeLienRechercheDuServeurEtLitLesAnnonces() {
        serveur.sur("GET", "/", 200, HAL, RACINE).sur("GET", "/api/objets", 200, HAL, DEUX_ANNONCES);

        PageAnnonces page = client.rechercher(Map.of());

        assertThat(serveur.requetes()).extracting(ServeurFactice.Requete::chemin).containsExactly("/", "/api/objets");
        assertThat(page.total()).isEqualTo(2);
        assertThat(page.annonces()).extracting(Annonce::id).containsExactly(26L, 12L);
        Annonce velo = page.annonces().get(1);
        assertThat(velo.titre()).isEqualTo("Vélo de ville");
        assertThat(velo.etat()).isEqualTo("A_REPARER");
        assertThat(velo.ville()).isEqualTo("Clermont-Ferrand");
        assertThat(velo.motsCles()).containsExactly("velo", "transport");
        assertThat(velo.donneur()).isEqualTo("marie");
    }

    @Test
    void recherche_criteresDeveloppesDansLeModeleDeLien() {
        serveur.sur("GET", "/", 200, HAL, RACINE).sur("GET", "/api/objets", 200, HAL, DEUX_ANNONCES);
        Map<String, String> criteres = new LinkedHashMap<>();
        criteres.put("departement", "63");
        criteres.put("motsCles", "velo");

        client.rechercher(criteres);

        assertThat(serveur.derniere().parametres()).isEqualTo("departement=63&motsCles=velo");
    }

    @Test
    void recherche_demandeUneRepresentationHypermedia() {
        serveur.sur("GET", "/", 200, HAL, RACINE).sur("GET", "/api/objets", 200, HAL, DEUX_ANNONCES);

        client.rechercher(Map.of());

        assertThat(serveur.derniere().entetes().get("accept")).contains("hal");
    }

    @Test
    void recherche_pageVideSansEmbedded_listeVide() {
        serveur.sur("GET", "/", 200, HAL, RACINE).sur("GET", "/api/objets", 200, HAL,
                "{\"page\":{\"size\":20,\"totalElements\":0,\"totalPages\":0,\"number\":0}}");

        PageAnnonces page = client.rechercher(Map.of());

        assertThat(page.annonces()).isEmpty();
        assertThat(page.total()).isZero();
    }

    @Test
    void erreurDuServeur_problemJson_titreEtDetailDansLException() {
        serveur.sur("GET", "/", 200, HAL, RACINE).sur("GET", "/api/objets", 400, "application/problem+json",
                "{\"title\":\"Requête invalide\",\"detail\":\"departement : 2 chiffres attendus\"}");

        assertThatThrownBy(() -> client.rechercher(Map.of("departement", "x")))
                .isInstanceOfSatisfying(ErreurApi.class, e -> {
                    assertThat(e.statut()).isEqualTo(400);
                    assertThat(e.getMessage()).contains("Requête invalide").contains("2 chiffres attendus");
                });
    }

    @Test
    void relationAbsenteDeLaRacine_erreurClaire() {
        serveur.sur("GET", "/", 200, HAL, "{\"_links\":{\"self\":{\"href\":\"%URL%/\"}}}");

        assertThatThrownBy(() -> client.rechercher(Map.of()))
                .isInstanceOf(ErreurApi.class)
                .hasMessageContaining("recherche");
    }

    @Test
    void modeleUri_ignoreLesVariablesAbsentesEtEncodeLesValeurs() {
        Map<String, String> valeurs = new LinkedHashMap<>();
        valeurs.put("texte", "vélo d'enfant");
        valeurs.put("page", "2");

        String uri = ModeleUri.developper("http://h/annonces{?texte,departement,page}", valeurs);

        assertThat(uri).isEqualTo("http://h/annonces?texte=v%C3%A9lo+d%27enfant&page=2");
    }

    @Test
    void modeleUri_sansValeur_pasDePointDInterrogation() {
        assertThat(ModeleUri.developper("http://h/annonces{?texte,page}", Map.of())).isEqualTo("http://h/annonces");
    }
}
