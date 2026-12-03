package fr.isima.web.dons.client;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Point d'entrée de la ligne de commande : règle l'adresse du serveur ({@code --url}, sinon la
 * variable {@code DONS_URL}, sinon {@code http://localhost:8080/}) et l'emplacement du fichier de jeton
 * ({@code DONS_JETON_FICHIER}, sinon {@code ~/.dons/jeton}), puis délègue à {@link Cli}.
 */
public final class ClientCli {

    private static final String URL_PAR_DEFAUT = "http://localhost:8080/";

    private ClientCli() {
    }

    public static void main(String[] arguments) {
        System.exit(lancer(arguments, System.getenv(), System.out, System.err, ClientCli::motDePasseAuClavier));
    }

    public static int lancer(String[] arguments, Map<String, String> environnement, PrintStream sortie,
                             PrintStream erreur, Supplier<String> motDePasse) {
        String adresse = environnement.getOrDefault("DONS_URL", URL_PAR_DEFAUT);
        String[] commande = arguments;
        if (arguments.length > 0 && arguments[0].equals("--url")) {
            if (arguments.length < 2) {
                erreur.println("Erreur : l'option --url attend une adresse");
                return 2;
            }
            adresse = arguments[1];
            commande = Arrays.copyOfRange(arguments, 2, arguments.length);
        }
        URI racine;
        try {
            racine = new URI(adresse.endsWith("/") ? adresse : adresse + "/");
            if (racine.getScheme() == null || !racine.getScheme().startsWith("http") || racine.getHost() == null) {
                throw new URISyntaxException(adresse, "adresse http(s) attendue");
            }
        } catch (URISyntaxException e) {
            erreur.println("Erreur : adresse invalide pour --url ou DONS_URL : " + adresse);
            return 2;
        }
        Path fichier = environnement.containsKey("DONS_JETON_FICHIER")
                ? Path.of(environnement.get("DONS_JETON_FICHIER"))
                : Path.of(System.getProperty("user.home"), ".dons", "jeton");
        return new Cli(new ClientDons(racine), new StockageJeton(fichier, Clock.systemUTC()), sortie, erreur,
                motDePasse).executer(commande);
    }

    /** Saisie masquée sur un terminal ; à défaut (entrée redirigée), première ligne de l'entrée standard. */
    private static String motDePasseAuClavier() {
        Console console = System.console();
        if (console != null) {
            return new String(console.readPassword("Mot de passe : "));
        }
        try {
            String ligne = new BufferedReader(new InputStreamReader(System.in, Charset.defaultCharset())).readLine();
            return ligne == null ? "" : ligne;
        } catch (IOException e) {
            throw new UncheckedIOException("Impossible de lire le mot de passe", e);
        }
    }
}
