package fr.isima.web.dons.unitaire;

import static org.assertj.core.api.Assertions.assertThat;

import fr.isima.web.dons.client.Cli;
import fr.isima.web.dons.client.ClientDons;
import fr.isima.web.dons.client.StockageJeton;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Commandes de la ligne de commande. Chaque exécution construit un nouveau client (comme un
 * nouveau processus) ; seul le fichier de jeton relie deux commandes.
 */
class CliTest {

    private static final String HAL = "application/hal+json";

    private static final String RACINE = """
            {"_links":{"self":{"href":"%URL%/"},
              "jetons":{"href":"%URL%/auth/tokens"},
              "annonces":{"href":"%URL%/api/objets"},
              "recherche":{"href":"%URL%/api/objets{?texte,departement,motsCles,page,size}","templated":true}}}
            """;

    private static final String ANNONCES = """
            {"_embedded":{"annonces":[
              {"id":12,"titre":"Vélo de ville","etat":"A_REPARER","statut":"PUBLIEE",
               "zone":{"codePostal":"63000","ville":"Clermont-Ferrand"},
               "motsCles":["velo","transport"],"donneurPseudo":"marie"}]},
             "page":{"size":20,"totalElements":1,"totalPages":1,"number":0},
             "_templates":{"default":{"method":"POST","contentType":"application/json",
               "target":"%URL%/api/objets/nouveau",
               "properties":[
                 {"name":"titre","required":true},{"name":"description","required":true},
                 {"name":"etat","required":true,"options":{"inline":["NEUF","BON_ETAT","A_REPARER"]}},
                 {"name":"codePostal","required":true},{"name":"ville","required":true},
                 {"name":"modeRemise","required":true,"options":{"inline":["MAIN_PROPRE","ENVOI"]}},
                 {"name":"motsCles"},{"name":"statut"}]}}}
            """;

    private static final String ANNONCE_CREEE = """
            {"id":99,"titre":"Lampe de chevet","etat":"BON_ETAT","statut":"PUBLIEE",
             "zone":{"codePostal":"63000","ville":"Clermont-Ferrand"},"motsCles":["luminaire"],"donneurPseudo":"marie"}
            """;

    private static final Instant MAINTENANT = Instant.parse("2026-12-03T15:00:00Z");

    @TempDir
    Path dossier;

    private ServeurFactice serveur;
    private ByteArrayOutputStream sortie;
    private ByteArrayOutputStream erreur;

    @BeforeEach
    void preparer() {
        serveur = new ServeurFactice()
                .sur("GET", "/", 200, HAL, RACINE)
                .sur("GET", "/api/objets", 200, HAL, ANNONCES)
                .sur("POST", "/auth/tokens", 201, "application/json",
                        "{\"jeton\":\"abc.def\",\"expireLe\":\"2026-12-03T16:31:19Z\"}")
                .sur("POST", "/api/objets/nouveau", 201, HAL, ANNONCE_CREEE);
        sortie = new ByteArrayOutputStream();
        erreur = new ByteArrayOutputStream();
    }

    @AfterEach
    void arreter() {
        serveur.close();
    }

    /** Une exécution du programme : nouveau client, même fichier de jeton. */
    private int lancer(String... arguments) {
        return lancerAvecClavier("saisi-au-clavier", arguments);
    }

    private int lancerAvecClavier(String motDePasseSaisi, String... arguments) {
        StockageJeton stockage = new StockageJeton(dossier.resolve("jeton"), Clock.fixed(MAINTENANT, ZoneOffset.UTC));
        Cli cli = new Cli(new ClientDons(URI.create(serveur.url() + "/")), stockage,
                new PrintStream(sortie, true, StandardCharsets.UTF_8),
                new PrintStream(erreur, true, StandardCharsets.UTF_8), () -> motDePasseSaisi);
        return cli.executer(arguments);
    }

    private String texte() {
        return sortie.toString(StandardCharsets.UTF_8);
    }

    private String messagesDErreur() {
        return erreur.toString(StandardCharsets.UTF_8);
    }

    private static final String[] PUBLICATION = {"publier", "--titre", "Lampe de chevet", "--description",
            "Lampe en laiton, abat-jour en lin", "--etat", "BON_ETAT", "--code-postal", "63000",
            "--ville", "Clermont-Ferrand", "--mode-remise", "MAIN_PROPRE", "--mots-cles", "luminaire"};

    // ------------------------------------------------------------------ connexion

    @Test
    void connexion_conserveLeJetonSansAfficherNiJetonNiMotDePasse() {
        int code = lancer("connexion", "marie", "--mot-de-passe", "motdepasse");

        assertThat(code).isZero();
        assertThat(texte()).contains("marie").doesNotContain("abc.def").doesNotContain("motdepasse");
        assertThat(dossier.resolve("jeton")).exists();
    }

    @Test
    void connexionSansMotDePasseSurLaLigne_leDemandeAuClavier() {
        int code = lancerAvecClavier("clavier-secret", "connexion", "marie");

        assertThat(code).isZero();
        assertThat(serveur.derniere().corps()).contains("clavier-secret");
        assertThat(texte()).doesNotContain("clavier-secret");
    }

    @Test
    void connexionRefusee_codeUnEtMessageSansTraceDePile() {
        serveur.sur("POST", "/auth/tokens", 401, "application/problem+json",
                "{\"title\":\"Authentification requise\",\"detail\":\"Pseudo ou mot de passe incorrect\"}");

        int code = lancer("connexion", "marie", "--mot-de-passe", "faux");

        assertThat(code).isEqualTo(1);
        assertThat(messagesDErreur()).contains("Erreur").contains("incorrect").doesNotContain("\tat ");
        assertThat(dossier.resolve("jeton")).doesNotExist();
    }

    @Test
    void deconnexion_effaceLeJeton() {
        lancer("connexion", "marie", "--mot-de-passe", "motdepasse");

        int code = lancer("deconnexion");

        assertThat(code).isZero();
        assertThat(dossier.resolve("jeton")).doesNotExist();
    }

    // ------------------------------------------------------------------- annonces

    @Test
    void annonces_transmetLesCriteresEtAfficheUnTableau() {
        int code = lancer("annonces", "--departement", "63", "--mots-cles", "velo");

        assertThat(code).isZero();
        assertThat(serveur.requetes()).anySatisfy(r ->
                assertThat(r.parametres()).isEqualTo("departement=63&motsCles=velo"));
        assertThat(texte()).contains("12").contains("Vélo de ville").contains("Clermont-Ferrand")
                .contains("velo, transport").contains("1 annonce");
    }

    @Test
    void annonces_aucunResultat_lIndique() {
        serveur.sur("GET", "/api/objets", 200, HAL, "{\"page\":{\"totalElements\":0,\"number\":0}}");

        assertThat(lancer("annonces")).isZero();
        assertThat(texte()).contains("Aucune annonce");
    }

    @Test
    void annonces_apresConnexionDansUneExecutionPrecedente_presenteLeJeton() {
        lancer("connexion", "marie", "--mot-de-passe", "motdepasse");

        lancer("annonces");

        ServeurFactice.Requete recherche = serveur.requetes().stream()
                .filter(r -> r.chemin().equals("/api/objets")).findFirst().orElseThrow();
        assertThat(recherche.entetes().get("authorization")).isEqualTo("Bearer abc.def");
    }

    // -------------------------------------------------------------------- publier

    @Test
    void publier_creeLAnnoncePublieeParDefaut() {
        int code = lancer(PUBLICATION);

        assertThat(code).isZero();
        assertThat(texte()).contains("99").contains("Lampe de chevet");
        assertThat(serveur.derniere().corps()).contains("\"statut\":\"PUBLIEE\"")
                .contains("\"motsCles\":[\"luminaire\"]").contains("\"codePostal\":\"63000\"");
    }

    @Test
    void publierAvecBrouillon_leStatutEstBrouillon() {
        String[] arguments = java.util.Arrays.copyOf(PUBLICATION, PUBLICATION.length + 1);
        arguments[arguments.length - 1] = "--brouillon";

        assertThat(lancer(arguments)).isZero();
        assertThat(serveur.derniere().corps()).contains("\"statut\":\"BROUILLON\"");
    }

    @Test
    void publierIncomplet_signaleLesChampsManquantsSansRienEnvoyer() {
        int code = lancer("publier", "--titre", "Lampe de chevet");

        assertThat(code).isEqualTo(1);
        assertThat(messagesDErreur()).contains("description").contains("ville");
        assertThat(serveur.requetes()).noneMatch(r -> r.methode().equals("POST"));
    }

    // ---------------------------------------------------------------------- usage

    @Test
    void commandeInconnue_usageSurLaSortieDErreurEtCodeDeux() {
        int code = lancer("voler");

        assertThat(code).isEqualTo(2);
        assertThat(messagesDErreur()).contains("voler").contains("annonces").contains("publier");
    }

    @Test
    void optionInconnue_codeDeux() {
        assertThat(lancer("annonces", "--couleur", "rouge")).isEqualTo(2);
        assertThat(messagesDErreur()).contains("--couleur");
    }

    @Test
    void sansArgument_afficheLAide() {
        assertThat(lancer()).isZero();
        assertThat(texte()).contains("connexion").contains("annonces").contains("publier");
    }
}
