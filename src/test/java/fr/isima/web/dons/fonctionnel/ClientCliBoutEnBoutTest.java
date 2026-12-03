package fr.isima.web.dons.fonctionnel;

import static org.assertj.core.api.Assertions.assertThat;

import fr.isima.web.dons.client.ClientCli;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/**
 * La ligne de commande contre la vraie application, sur un vrai port : elle ne connaît que l'adresse
 * racine et découvre le reste par les liens et les modèles HAL-FORMS. Profil {@code dev} : les comptes
 * de démonstration (marie / motdepasse) existent.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("dev")
class ClientCliBoutEnBoutTest {

    @LocalServerPort
    private int port;

    @TempDir
    Path dossier;

    private ByteArrayOutputStream sortie;
    private ByteArrayOutputStream erreur;

    @BeforeEach
    void preparer() {
        sortie = new ByteArrayOutputStream();
        erreur = new ByteArrayOutputStream();
    }

    private int lancer(String... arguments) {
        Map<String, String> environnement = Map.of(
                "DONS_URL", "http://localhost:" + port,
                "DONS_JETON_FICHIER", dossier.resolve("jeton").toString());
        return ClientCli.lancer(arguments, environnement, new PrintStream(sortie, true, StandardCharsets.UTF_8),
                new PrintStream(erreur, true, StandardCharsets.UTF_8), () -> "motdepasse");
    }

    private String texte() {
        return sortie.toString(StandardCharsets.UTF_8);
    }

    private String messagesDErreur() {
        return erreur.toString(StandardCharsets.UTF_8);
    }

    @Test
    void rechercheAnonyme_trouveLesAnnoncesDeDemonstration() {
        assertThat(lancer("annonces", "--departement", "63", "--mots-cles", "velo")).isZero();

        assertThat(texte()).contains("Vélo de ville à réviser");
    }

    @Test
    void parcoursComplet_connexion_publication_recherche_deconnexion() {
        assertThat(lancer("connexion", "marie")).isZero();
        assertThat(texte()).contains("Connecté en tant que marie");

        assertThat(lancer("publier", "--titre", "Lampe de chevet en laiton", "--description",
                "Lampe en laiton, abat-jour en lin", "--etat", "BON_ETAT", "--code-postal", "63000",
                "--ville", "Clermont-Ferrand", "--mode-remise", "MAIN_PROPRE", "--mots-cles", "luminaire"))
                .isZero();
        assertThat(texte()).contains("Lampe de chevet en laiton");

        sortie.reset();
        assertThat(lancer("annonces", "--texte", "chevet en laiton")).isZero();
        assertThat(texte()).contains("Lampe de chevet en laiton").contains("luminaire");

        assertThat(lancer("deconnexion")).isZero();
        assertThat(dossier.resolve("jeton")).doesNotExist();
    }

    @Test
    void publierSansEtreConnecte_refuseAvecUnMessageClair() {
        assertThat(lancer("publier", "--titre", "Lampe de chevet en laiton")).isEqualTo(1);

        assertThat(messagesDErreur()).contains("connectez-vous");
    }

    @Test
    void motDePasseIncorrect_erreurDuServeurAffichee() {
        assertThat(lancer("connexion", "marie", "--mot-de-passe", "faux")).isEqualTo(1);

        assertThat(messagesDErreur()).contains("401").contains("incorrect");
    }

    @Test
    void valeurInterditeParLeModeleDuServeur_refuseeAvantEnvoi() {
        lancer("connexion", "marie");

        assertThat(lancer("publier", "--titre", "Lampe de chevet en laiton", "--description",
                "Lampe en laiton, abat-jour en lin", "--etat", "CASSE", "--code-postal", "63000",
                "--ville", "Clermont-Ferrand", "--mode-remise", "MAIN_PROPRE")).isEqualTo(1);

        assertThat(messagesDErreur()).contains("CASSE").contains("A_REPARER");
    }
}
