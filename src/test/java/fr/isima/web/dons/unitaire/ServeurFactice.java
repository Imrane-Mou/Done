package fr.isima.web.dons.unitaire;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Serveur HTTP minimal pour les tests du client : répond avec des réponses préparées
 * et garde la trace des requêtes reçues (méthode, chemin, paramètres, en-têtes, corps).
 */
final class ServeurFactice implements AutoCloseable {

    /** Requête reçue ; les noms d'en-têtes sont en minuscules. */
    record Requete(String methode, String chemin, String parametres, Map<String, String> entetes, String corps) {
    }

    private record Reponse(int statut, String type, String corps) {
    }

    private final HttpServer serveur;
    private final List<Requete> requetes = new CopyOnWriteArrayList<>();
    private final Map<String, Reponse> reponses = new HashMap<>();

    ServeurFactice() {
        try {
            serveur = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        serveur.createContext("/", this::repondre);
        serveur.start();
    }

    /** Adresse de base, sans barre finale : {@code http://127.0.0.1:port}. */
    String url() {
        return "http://127.0.0.1:" + serveur.getAddress().getPort();
    }

    /** Prépare la réponse à {@code methode chemin} ({@code %URL%} est remplacé par l'adresse du serveur). */
    ServeurFactice sur(String methode, String chemin, int statut, String type, String corps) {
        reponses.put(methode + " " + chemin, new Reponse(statut, type, corps.replace("%URL%", url())));
        return this;
    }

    List<Requete> requetes() {
        return requetes;
    }

    Requete derniere() {
        return requetes.get(requetes.size() - 1);
    }

    private void repondre(HttpExchange echange) throws IOException {
        Map<String, String> entetes = new HashMap<>();
        echange.getRequestHeaders().forEach((nom, valeurs) -> entetes.put(nom.toLowerCase(), valeurs.get(0)));
        String corps = new String(echange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String chemin = echange.getRequestURI().getRawPath();
        requetes.add(new Requete(echange.getRequestMethod(), chemin, echange.getRequestURI().getRawQuery(),
                entetes, corps));

        Reponse reponse = reponses.getOrDefault(echange.getRequestMethod() + " " + chemin,
                new Reponse(404, "text/plain", "inconnu"));
        byte[] octets = reponse.corps().getBytes(StandardCharsets.UTF_8);
        echange.getResponseHeaders().add("Content-Type", reponse.type());
        echange.sendResponseHeaders(reponse.statut(), octets.length == 0 ? -1 : octets.length);
        if (octets.length > 0) {
            echange.getResponseBody().write(octets);
        }
        echange.close();
    }

    @Override
    public void close() {
        serveur.stop(0);
    }
}
