package fr.isima.web.dons.unitaire;

import static org.assertj.core.api.Assertions.assertThat;

import fr.isima.web.dons.client.ClientCli;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Réglages du programme : adresse du serveur, emplacement du fichier de jeton, erreurs d'usage. */
class ClientCliTest {

    private static final String HAL = "application/hal+json";
    private static final String RACINE = """
            {"_links":{"self":{"href":"%URL%/"},
              "jetons":{"href":"%URL%/auth/tokens"},
              "recherche":{"href":"%URL%/api/objets{?texte,page}","templated":true}}}
            """;

    @TempDir
    Path dossier;

    private ServeurFactice serveur;
    private ByteArrayOutputStream sortie;
    private ByteArrayOutputStream erreur;
    private final Map<String, String> environnement = new HashMap<>();

    @BeforeEach
    void preparer() {
        serveur = new ServeurFactice()
                .sur("GET", "/", 200, HAL, RACINE)
                .sur("GET", "/api/objets", 200, HAL, "{\"page\":{\"totalElements\":0,\"number\":0}}")
                .sur("POST", "/auth/tokens", 201, "application/json",
                        "{\"jeton\":\"abc.def\",\"expireLe\":\"2099-01-01T00:00:00Z\"}");
        sortie = new ByteArrayOutputStream();
        erreur = new ByteArrayOutputStream();
        environnement.put("DONS_JETON_FICHIER", dossier.resolve("mon-jeton").toString());
    }

    @AfterEach
    void arreter() {
        serveur.close();
    }

    private int lancer(String... arguments) {
        return ClientCli.lancer(arguments, environnement, new PrintStream(sortie, true, StandardCharsets.UTF_8),
                new PrintStream(erreur, true, StandardCharsets.UTF_8), () -> "motdepasse");
    }

    private String messagesDErreur() {
        return erreur.toString(StandardCharsets.UTF_8);
    }

    @Test
    void optionUrl_designeLeServeur() {
        int code = lancer("--url", serveur.url(), "annonces");

        assertThat(code).isZero();
        assertThat(serveur.requetes()).isNotEmpty();
    }

    @Test
    void variableDonsUrl_designeLeServeur() {
        environnement.put("DONS_URL", serveur.url());

        assertThat(lancer("annonces")).isZero();
        assertThat(serveur.requetes()).isNotEmpty();
    }

    @Test
    void optionUrlPrimeSurLaVariableDEnvironnement() {
        environnement.put("DONS_URL", "http://127.0.0.1:1");

        assertThat(lancer("--url", serveur.url(), "annonces")).isZero();
    }

    @Test
    void serveurInjoignable_messageClairEtCodeUn() {
        assertThat(lancer("--url", "http://127.0.0.1:1", "annonces")).isEqualTo(1);
        assertThat(messagesDErreur()).contains("injoignable").doesNotContain("\tat ");
    }

    @Test
    void fichierDeJeton_choisiParLEnvironnement() {
        assertThat(lancer("--url", serveur.url(), "connexion", "marie")).isZero();

        assertThat(dossier.resolve("mon-jeton")).exists();
    }

    @Test
    void urlInvalide_codeDeux() {
        assertThat(lancer("--url", "pas une url", "annonces")).isEqualTo(2);
        assertThat(messagesDErreur()).contains("--url");
    }

    @Test
    void optionUrlSansValeur_codeDeux() {
        assertThat(lancer("--url")).isEqualTo(2);
        assertThat(messagesDErreur()).contains("--url");
    }
}
