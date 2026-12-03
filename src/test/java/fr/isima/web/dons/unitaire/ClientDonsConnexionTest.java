package fr.isima.web.dons.unitaire;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import fr.isima.web.dons.client.ClientDons;
import fr.isima.web.dons.client.ErreurApi;
import fr.isima.web.dons.client.Jeton;
import java.net.URI;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Authentification : le client suit le lien {@code jetons} puis présente le jeton en {@code Bearer}. */
class ClientDonsConnexionTest {

    private static final String HAL = "application/hal+json";

    private static final String RACINE = """
            {"_links":{
              "self":{"href":"%URL%/"},
              "jetons":{"href":"%URL%/auth/tokens"},
              "recherche":{"href":"%URL%/api/objets{?texte,departement,motsCles,page,size}","templated":true}}}
            """;

    private static final String JETON = """
            {"jeton":"abc.def","expireLe":"2026-12-03T16:31:19Z"}
            """;

    private ServeurFactice serveur;
    private ClientDons client;

    @BeforeEach
    void preparer() {
        serveur = new ServeurFactice()
                .sur("GET", "/", 200, HAL, RACINE)
                .sur("GET", "/api/objets", 200, HAL, "{\"page\":{\"totalElements\":0,\"number\":0}}");
        client = new ClientDons(URI.create(serveur.url() + "/"));
    }

    @AfterEach
    void arreter() {
        serveur.close();
    }

    private ServeurFactice.Requete requeteDeRecherche() {
        return serveur.requetes().stream().filter(r -> r.chemin().equals("/api/objets")).findFirst().orElseThrow();
    }

    @Test
    void connecter_posteLesIdentifiantsSurLeLienJetonsEtRetourneLeJeton() {
        serveur.sur("POST", "/auth/tokens", 201, "application/json", JETON);

        Jeton jeton = client.connecter("marie", "motdepasse");

        assertThat(jeton.valeur()).isEqualTo("abc.def");
        assertThat(jeton.expireLe()).isEqualTo(Instant.parse("2026-12-03T16:31:19Z"));
        ServeurFactice.Requete envoyee = serveur.derniere();
        assertThat(envoyee.methode()).isEqualTo("POST");
        assertThat(envoyee.entetes().get("content-type")).startsWith("application/json");
        assertThat(envoyee.corps()).contains("\"pseudo\":\"marie\"").contains("\"motDePasse\":\"motdepasse\"");
    }

    @Test
    void apresConnexion_lesRequetesPortentLeJetonEnBearer() {
        serveur.sur("POST", "/auth/tokens", 201, "application/json", JETON);
        client.connecter("marie", "motdepasse");

        client.rechercher(Map.of());

        assertThat(requeteDeRecherche().entetes().get("authorization")).isEqualTo("Bearer abc.def");
    }

    @Test
    void sansConnexion_aucunEnteteAuthorization() {
        client.rechercher(Map.of());

        assertThat(requeteDeRecherche().entetes()).doesNotContainKey("authorization");
    }

    @Test
    void utiliserJeton_unJetonDejaObtenuEstPresente() {
        client.utiliserJeton(new Jeton("deja.obtenu", Instant.parse("2026-12-03T16:31:19Z")));

        client.rechercher(Map.of());

        assertThat(requeteDeRecherche().entetes().get("authorization")).isEqualTo("Bearer deja.obtenu");
    }

    @Test
    void motDePasseErrone_erreur401() {
        serveur.sur("POST", "/auth/tokens", 401, "application/problem+json",
                "{\"title\":\"Authentification requise\",\"detail\":\"Pseudo ou mot de passe incorrect\"}");

        assertThatThrownBy(() -> client.connecter("marie", "faux"))
                .isInstanceOfSatisfying(ErreurApi.class, e -> {
                    assertThat(e.statut()).isEqualTo(401);
                    assertThat(e.getMessage()).contains("incorrect");
                });
    }

    @Test
    void jetonRefuse_neSeRetrouvePasDansLeMessageDErreur() {
        serveur.sur("POST", "/auth/tokens", 401, "application/problem+json", "{\"title\":\"Refusé\"}");

        assertThatThrownBy(() -> client.connecter("marie", "secret-a-ne-pas-afficher"))
                .hasMessageNotContaining("secret-a-ne-pas-afficher");
    }
}
