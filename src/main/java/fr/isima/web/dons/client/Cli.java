package fr.isima.web.dons.client;

import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Commandes de la ligne de commande. Code de sortie : 0 succès, 1 erreur (serveur, réseau,
 * annonce incomplète), 2 mauvais usage (commande ou option inconnue).
 */
public class Cli {

    private static final String AIDE = """
            Client en ligne de commande de la plateforme de dons.

            Usage : dons [--url ADRESSE] COMMANDE [OPTIONS]

              connexion PSEUDO [--mot-de-passe MOT_DE_PASSE]
                  S'authentifie ; le jeton est conservé pour les commandes suivantes.
                  Sans --mot-de-passe, il est demandé au clavier.
              deconnexion
                  Oublie le jeton.
              annonces [--texte T] [--departement D] [--mots-cles a,b] [--page N] [--taille N]
                  Recherche des annonces.
              publier --titre T --description D --etat E --code-postal CP --ville V
                      --mode-remise M [--mots-cles a,b] [--brouillon]
                  Publie une annonce (en brouillon avec --brouillon). Il faut être connecté.

            L'adresse du serveur se règle avec --url ou la variable DONS_URL
            (défaut : http://localhost:8080/).
            """;

    private static final Map<String, Set<String>> OPTIONS_PAR_COMMANDE = Map.of(
            "connexion", Set.of("mot-de-passe"),
            "deconnexion", Set.of(),
            "annonces", Set.of("texte", "departement", "mots-cles", "page", "taille"),
            "publier", Set.of("titre", "description", "etat", "code-postal", "ville", "mode-remise", "mots-cles",
                    "brouillon"));

    /** Options qui ne prennent pas de valeur. */
    private static final Set<String> DRAPEAUX = Set.of("brouillon");

    private final ClientDons client;
    private final StockageJeton stockage;
    private final PrintStream sortie;
    private final PrintStream erreur;
    private final Supplier<String> motDePasseAuClavier;

    public Cli(ClientDons client, StockageJeton stockage, PrintStream sortie, PrintStream erreur,
               Supplier<String> motDePasseAuClavier) {
        this.client = client;
        this.stockage = stockage;
        this.sortie = sortie;
        this.erreur = erreur;
        this.motDePasseAuClavier = motDePasseAuClavier;
    }

    public int executer(String[] arguments) {
        if (arguments.length == 0 || Set.of("aide", "--aide", "-h").contains(arguments[0])) {
            sortie.print(AIDE);
            return 0;
        }
        String commande = arguments[0];
        if (!OPTIONS_PAR_COMMANDE.containsKey(commande)) {
            return usage("Commande inconnue : " + commande);
        }
        try {
            Arguments analyse = analyser(commande, Arrays.asList(arguments).subList(1, arguments.length));
            return switch (commande) {
                case "connexion" -> connexion(analyse);
                case "deconnexion" -> deconnexion();
                case "annonces" -> annonces(analyse);
                default -> publier(analyse);
            };
        } catch (ErreurUsage e) {
            return usage(e.getMessage());
        } catch (ErreurApi | UncheckedIOException e) {
            erreur.println("Erreur : " + e.getMessage());
            return 1;
        }
    }

    // ------------------------------------------------------------------ commandes

    private int connexion(Arguments analyse) {
        if (analyse.positionnels().size() != 1) {
            throw new ErreurUsage("connexion attend un pseudo");
        }
        String pseudo = analyse.positionnels().get(0);
        String motDePasse = analyse.options().containsKey("mot-de-passe")
                ? analyse.options().get("mot-de-passe") : motDePasseAuClavier.get();
        Jeton jeton = client.connecter(pseudo, motDePasse);
        stockage.enregistrer(jeton);
        sortie.println("Connecté en tant que " + pseudo + " (jeton valable jusqu'au " + jeton.expireLe() + ").");
        return 0;
    }

    private int deconnexion() {
        stockage.effacer();
        sortie.println("Déconnecté.");
        return 0;
    }

    private int annonces(Arguments analyse) {
        reprendreLaConnexion();
        Map<String, String> criteres = new LinkedHashMap<>();
        correspondance(analyse, criteres, "texte", "texte");
        correspondance(analyse, criteres, "departement", "departement");
        correspondance(analyse, criteres, "mots-cles", "motsCles");
        correspondance(analyse, criteres, "page", "page");
        correspondance(analyse, criteres, "taille", "size");
        PageAnnonces page = client.rechercher(criteres);
        if (page.annonces().isEmpty()) {
            sortie.println("Aucune annonce.");
            return 0;
        }
        afficher(page);
        return 0;
    }

    private int publier(Arguments analyse) {
        reprendreLaConnexion();
        Map<String, Object> champs = new LinkedHashMap<>();
        for (String[] paire : new String[][] {{"titre", "titre"}, {"description", "description"}, {"etat", "etat"},
                {"code-postal", "codePostal"}, {"ville", "ville"}, {"mode-remise", "modeRemise"}}) {
            if (analyse.options().containsKey(paire[0])) {
                champs.put(paire[1], analyse.options().get(paire[0]));
            }
        }
        if (analyse.options().containsKey("mots-cles")) {
            champs.put("motsCles", Arrays.stream(analyse.options().get("mots-cles").split(","))
                    .map(String::strip).filter(mot -> !mot.isEmpty()).toList());
        }
        champs.put("statut", analyse.options().containsKey("brouillon") ? "BROUILLON" : "PUBLIEE");
        Annonce annonce = client.publier(champs);
        sortie.println("Annonce " + annonce.id() + " créée : " + annonce.titre());
        return 0;
    }

    // --------------------------------------------------------------------- sortie

    private void afficher(PageAnnonces page) {
        List<String[]> lignes = new ArrayList<>();
        lignes.add(new String[] {"ID", "TITRE", "ÉTAT", "LIEU", "MOTS-CLÉS"});
        for (Annonce a : page.annonces()) {
            lignes.add(new String[] {String.valueOf(a.id()), a.titre(), a.etat(), a.ville(),
                    String.join(", ", a.motsCles())});
        }
        int[] largeurs = new int[5];
        for (String[] ligne : lignes) {
            for (int i = 0; i < 5; i++) {
                largeurs[i] = Math.max(largeurs[i], ligne[i].length());
            }
        }
        for (String[] ligne : lignes) {
            StringBuilder texte = new StringBuilder();
            for (int i = 0; i < 5; i++) {
                texte.append(String.format("%-" + largeurs[i] + "s", ligne[i])).append(i < 4 ? "  " : "");
            }
            sortie.println(texte.toString().stripTrailing());
        }
        sortie.println();
        sortie.println(page.total() + (page.total() > 1 ? " annonces" : " annonce")
                + " au total, page " + (page.numero() + 1) + ".");
    }

    // ------------------------------------------------------------------ utilitaires

    private void reprendreLaConnexion() {
        stockage.charger().ifPresent(client::utiliserJeton);
    }

    private static void correspondance(Arguments analyse, Map<String, String> criteres, String option, String critere) {
        if (analyse.options().containsKey(option)) {
            criteres.put(critere, analyse.options().get(option));
        }
    }

    private int usage(String probleme) {
        erreur.println("Erreur : " + probleme);
        erreur.println("Commandes : connexion, deconnexion, annonces, publier (« dons aide » pour le détail).");
        return 2;
    }

    private record Arguments(Map<String, String> options, List<String> positionnels) {
    }

    private static Arguments analyser(String commande, List<String> arguments) {
        Set<String> permises = OPTIONS_PAR_COMMANDE.get(commande);
        Map<String, String> options = new LinkedHashMap<>();
        List<String> positionnels = new ArrayList<>();
        for (int i = 0; i < arguments.size(); i++) {
            String argument = arguments.get(i);
            if (!argument.startsWith("--")) {
                positionnels.add(argument);
                continue;
            }
            String nom = argument.substring(2);
            if (!permises.contains(nom)) {
                throw new ErreurUsage("Option inconnue pour « " + commande + " » : " + argument);
            }
            if (DRAPEAUX.contains(nom)) {
                options.put(nom, "");
            } else if (i + 1 < arguments.size()) {
                options.put(nom, arguments.get(++i));
            } else {
                throw new ErreurUsage("L'option " + argument + " attend une valeur");
            }
        }
        return new Arguments(options, positionnels);
    }

    private static class ErreurUsage extends RuntimeException {
        ErreurUsage(String message) {
            super(message);
        }
    }
}
