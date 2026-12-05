import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Test de charge sans dépendance : {@code java scripts/charge/Charge.java [options]}.
 *
 * <p>N utilisateurs virtuels enchaînent, pendant une durée donnée, un scénario réaliste
 * (consultation anonyme de la liste et du détail, recherche, espace personnel avec jeton).
 * Le rapport donne le débit, les latences (p50/p95/p99), les erreurs, la répartition entre
 * instances ({@code X-Instance}) et l'efficacité du cache ({@code X-Cache-Statut}).
 *
 * <p>Options : {@code --url} (défaut http://localhost:8080/dons), {@code --utilisateurs} (50),
 * {@code --duree} en secondes (30), {@code --pseudo}/{@code --mot-de-passe} d'un compte existant
 * (créé au besoin).
 */
public final class Charge {

    private record Resultat(String etape, int statut, long nanos, String instance, String cache) {
    }

    private static final List<Resultat> RESULTATS = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final AtomicInteger ERREURS_RESEAU = new AtomicInteger();

    public static void main(String[] args) throws Exception {
        System.setOut(new java.io.PrintStream(System.out, true, java.nio.charset.StandardCharsets.UTF_8));
        Map<String, String> options = lire(args);
        String base = options.getOrDefault("url", "http://localhost:8080/dons").replaceAll("/$", "");
        int utilisateurs = Integer.parseInt(options.getOrDefault("utilisateurs", "50"));
        long duree = Long.parseLong(options.getOrDefault("duree", "30"));
        String pseudo = options.getOrDefault("pseudo", "charge");
        String motDePasse = options.getOrDefault("mot-de-passe", "motdepasse123");

        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        String jeton = preparerCompte(client, base, pseudo, motDePasse);
        if (identifiantsAnnonces(client, base).size() < 5) {
            semer(client, base, jeton, 20);
        }
        List<Long> ids = identifiantsAnnonces(client, base);
        System.out.printf("Cible %s : %d utilisateurs, %d s, %d annonces connues%n", base, utilisateurs, duree, ids.size());

        long fin = System.nanoTime() + Duration.ofSeconds(duree).toNanos();
        AtomicLong debut = new AtomicLong(System.nanoTime());
        List<Thread> fils = new ArrayList<>();
        for (int u = 0; u < utilisateurs; u++) {
            fils.add(Thread.ofVirtual().start(() -> {
                while (System.nanoTime() < fin) {
                    scenario(client, base, jeton, ids);
                }
            }));
        }
        for (Thread fil : fils) {
            fil.join();
        }
        rapport((System.nanoTime() - debut.get()) / 1e9);
    }

    private static void scenario(HttpClient client, String base, String jeton, List<Long> ids) {
        ThreadLocalRandom hasard = ThreadLocalRandom.current();
        appeler(client, "liste", base + "/annonces?page=" + hasard.nextInt(3), null);
        if (!ids.isEmpty()) {
            long id = ids.get(hasard.nextInt(ids.size()));
            appeler(client, "detail", base + "/annonces/" + id, null);
        }
        appeler(client, "recherche", base + "/annonces?texte=" + new String[]{"velo", "table", "livre", "chaise"}[hasard.nextInt(4)], null);
        appeler(client, "mon-espace", base + "/moi", jeton);
    }

    private static void appeler(HttpClient client, String etape, String url, String jeton) {
        HttpRequest.Builder requete = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json");
        if (jeton != null) {
            requete.header("Authorization", "Bearer " + jeton);
        }
        long debut = System.nanoTime();
        try {
            HttpResponse<Void> reponse = client.send(requete.build(), HttpResponse.BodyHandlers.discarding());
            RESULTATS.add(new Resultat(etape, reponse.statusCode(), System.nanoTime() - debut,
                    reponse.headers().firstValue("X-Instance").map(Charge::derniere).orElse("?"),
                    reponse.headers().firstValue("X-Cache-Statut").orElse("-")));
        } catch (Exception e) {
            ERREURS_RESEAU.incrementAndGet();
        }
    }

    /** {@code X-Instance} liste les instances essayées ; la dernière est celle qui a répondu. */
    private static String derniere(String valeur) {
        String[] parties = valeur.split(",\\s*");
        return parties[parties.length - 1];
    }

    private static void rapport(double secondes) {
        System.out.printf("%nDurée mesurée : %.1f s, %d requêtes, %.0f req/s, %d erreurs réseau%n",
                secondes, RESULTATS.size(), RESULTATS.size() / secondes, ERREURS_RESEAU.get());

        System.out.printf("%n%-12s %8s %8s %8s %8s %8s%n", "étape", "requêtes", "p50 ms", "p95 ms", "p99 ms", "non-2xx");
        Map<String, List<Resultat>> parEtape = new TreeMap<>();
        RESULTATS.forEach(r -> parEtape.computeIfAbsent(r.etape(), k -> new ArrayList<>()).add(r));
        parEtape.put("TOTAL", RESULTATS);
        parEtape.forEach((etape, liste) -> {
            long[] t = liste.stream().mapToLong(Resultat::nanos).sorted().toArray();
            long anormaux = liste.stream().filter(r -> r.statut() / 100 != 2).count();
            System.out.printf("%-12s %8d %8.1f %8.1f %8.1f %8d%n", etape, liste.size(),
                    percentile(t, 50), percentile(t, 95), percentile(t, 99), anormaux);
        });

        System.out.println("\nCodes HTTP : " + compter(Resultat::statut));
        System.out.println("Instances  : " + compter(Resultat::instance));
        System.out.println("Cache nginx: " + compter(Resultat::cache));
    }

    private static Map<Object, Long> compter(java.util.function.Function<Resultat, Object> cle) {
        Map<Object, Long> comptes = new TreeMap<>();
        RESULTATS.forEach(r -> comptes.merge(String.valueOf(cle.apply(r)), 1L, Long::sum));
        return comptes;
    }

    private static double percentile(long[] tries, int p) {
        if (tries.length == 0) {
            return 0;
        }
        return tries[Math.min(tries.length - 1, (int) Math.ceil(p / 100.0 * tries.length) - 1)] / 1e6;
    }

    /** Crée le compte s'il n'existe pas, puis retourne un jeton. */
    private static String preparerCompte(HttpClient client, String base, String pseudo, String motDePasse) throws Exception {
        String inscription = "{\"pseudo\":\"" + pseudo + "\",\"motDePasse\":\"" + motDePasse
                + "\",\"email\":\"" + pseudo + "@example.org\",\"nomAffichage\":\"Compte de charge\"}";
        envoyer(client, base + "/utilisateurs", inscription);
        HttpResponse<String> reponse = envoyer(client, base + "/jetons",
                "{\"pseudo\":\"" + pseudo + "\",\"motDePasse\":\"" + motDePasse + "\"}");
        if (reponse.statusCode() != 201) {
            throw new IllegalStateException("Connexion impossible (" + reponse.statusCode() + ") : " + reponse.body());
        }
        return reponse.body().replaceAll("(?s).*\"jeton\"\\s*:\\s*\"([^\"]+)\".*", "$1");
    }

    private static HttpResponse<String> envoyer(HttpClient client, String url, String json) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url)).header("Content-Type", "application/json")
                .header("Accept", "application/json").POST(HttpRequest.BodyPublishers.ofString(json)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    /** Publie des annonces de démonstration pour que le scénario consulte de vrais détails. */
    private static void semer(HttpClient client, String base, String jeton, int nombre) throws Exception {
        String[] objets = {"Vélo de ville", "Table basse", "Livres de cuisine", "Chaise en bois", "Lampe de bureau"};
        for (int i = 0; i < nombre; i++) {
            String json = "{\"titre\":\"" + objets[i % objets.length] + " n°" + i + "\",\"description\":\"Don de démonstration\","
                    + "\"etat\":\"BON_ETAT\",\"codePostal\":\"63000\",\"ville\":\"Clermont-Ferrand\","
                    + "\"modeRemise\":\"MAIN_PROPRE\",\"motsCles\":[\"demo\"],\"statut\":\"PUBLIEE\"}";
            client.send(HttpRequest.newBuilder(URI.create(base + "/annonces")).header("Authorization", "Bearer " + jeton)
                    .header("Content-Type", "application/json").header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.discarding());
        }
    }

    private static List<Long> identifiantsAnnonces(HttpClient client, String base) throws Exception {
        HttpResponse<String> reponse = client.send(HttpRequest.newBuilder(URI.create(base + "/annonces?size=100&x=" + System.nanoTime()))
                .header("Accept", "application/hal+json").build(), HttpResponse.BodyHandlers.ofString());
        List<Long> ids = new ArrayList<>();
        var m = java.util.regex.Pattern.compile("\"id\"\\s*:\\s*(\\d+)").matcher(reponse.body());
        while (m.find()) {
            ids.add(Long.parseLong(m.group(1)));
        }
        return ids;
    }

    private static Map<String, String> lire(String[] args) {
        Map<String, String> options = new ConcurrentHashMap<>();
        for (int i = 0; i + 1 < args.length; i += 2) {
            options.put(args[i].replaceFirst("^--", ""), args[i + 1]);
        }
        return options;
    }
}
