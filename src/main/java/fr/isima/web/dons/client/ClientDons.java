package fr.isima.web.dons.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Client de la plateforme de dons, <b>piloté par l'hypermédia</b> : il ne connaît que
 * l'adresse racine et découvre les autres URL dans les liens ({@code _links}) des
 * représentations HAL, comme le fait un navigateur en suivant des liens.
 */
public class ClientDons {

    /** Représentations acceptées, par ordre de préférence. */
    private static final String ACCEPT =
            "application/prs.hal-forms+json, application/hal+json;q=0.9, application/json;q=0.5";

    private final URI racine;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper json = new ObjectMapper();

    public ClientDons(URI racine) {
        this.racine = racine;
    }

    /** Recherche d'annonces : suit le lien {@code recherche} de la racine et le développe avec les critères. */
    public PageAnnonces rechercher(Map<String, String> criteres) {
        String modele = lien(lire(racine), "recherche");
        JsonNode page = lire(URI.create(ModeleUri.developper(modele, criteres)));
        List<Annonce> annonces = new ArrayList<>();
        for (JsonNode noeud : page.path("_embedded").path("annonces")) {
            annonces.add(annonce(noeud));
        }
        return new PageAnnonces(annonces, page.path("page").path("totalElements").asLong(annonces.size()),
                page.path("page").path("number").asInt());
    }

    private static Annonce annonce(JsonNode noeud) {
        List<String> motsCles = new ArrayList<>();
        noeud.path("motsCles").forEach(mot -> motsCles.add(mot.asText()));
        return new Annonce(noeud.path("id").asLong(), noeud.path("titre").asText(), noeud.path("etat").asText(),
                noeud.path("zone").path("ville").asText(), noeud.path("zone").path("codePostal").asText(),
                motsCles, noeud.path("donneurPseudo").asText());
    }

    /** Adresse (ou modèle d'adresse) de la relation {@code rel} dans la représentation. */
    private static String lien(JsonNode document, String rel) {
        JsonNode href = document.path("_links").path(rel).path("href");
        if (href.isMissingNode()) {
            throw new ErreurApi(0, "Le serveur ne propose pas la relation « " + rel + " »");
        }
        return href.asText();
    }

    private JsonNode lire(URI uri) {
        HttpRequest requete = HttpRequest.newBuilder(uri).header("Accept", ACCEPT).GET().build();
        HttpResponse<String> reponse = envoyer(requete);
        if (reponse.statusCode() / 100 != 2) {
            throw erreur(reponse);
        }
        try {
            return json.readTree(reponse.body());
        } catch (IOException e) {
            throw new ErreurApi("Réponse illisible de " + uri, e);
        }
    }

    private HttpResponse<String> envoyer(HttpRequest requete) {
        try {
            return http.send(requete, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new ErreurApi("Serveur injoignable (" + requete.uri().getAuthority() + ") : " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ErreurApi("Requête interrompue", e);
        }
    }

    /** Erreur HTTP, avec le titre et le détail du {@code problem+json} s'ils sont fournis (RFC 9457). */
    private ErreurApi erreur(HttpResponse<String> reponse) {
        StringBuilder message = new StringBuilder("HTTP ").append(reponse.statusCode());
        try {
            JsonNode probleme = json.readTree(reponse.body());
            if (probleme.hasNonNull("title")) {
                message.append(" – ").append(probleme.get("title").asText());
            }
            if (probleme.hasNonNull("detail")) {
                message.append(" : ").append(probleme.get("detail").asText());
            }
        } catch (IOException | RuntimeException e) {
            // corps absent ou non JSON : le code HTTP suffit
        }
        return new ErreurApi(reponse.statusCode(), message.toString());
    }
}
