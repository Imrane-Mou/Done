package fr.isima.web.dons.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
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

    private Jeton jeton;

    public ClientDons(URI racine) {
        this.racine = racine;
    }

    /** Présente désormais ce jeton (obtenu par {@link #connecter} lors d'une exécution précédente, par exemple). */
    public void utiliserJeton(Jeton jeton) {
        this.jeton = jeton;
    }

    /**
     * Authentification : suit le lien {@code jetons} de la racine, y envoie le pseudo et le mot de passe
     * et retient le jeton reçu, présenté ensuite à chaque requête.
     */
    public Jeton connecter(String pseudo, String motDePasse) {
        URI uri = URI.create(lien(lire(racine), "jetons"));
        String corps;
        try {
            corps = json.writeValueAsString(Map.of("pseudo", pseudo, "motDePasse", motDePasse));
        } catch (IOException e) {
            throw new ErreurApi("Identifiants illisibles", e);
        }
        HttpRequest requete = requete(uri).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(corps)).build();
        JsonNode reponse = lire(requete);
        this.jeton = new Jeton(reponse.path("jeton").asText(), Instant.parse(reponse.path("expireLe").asText()));
        return jeton;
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

    /**
     * Publie une annonce. Le serveur décrit lui-même l'écriture possible dans le modèle HAL-FORMS de la
     * collection (adresse, champs obligatoires, valeurs permises), qui n'existe que pour un utilisateur
     * connecté : le client le respecte avant d'envoyer quoi que ce soit.
     */
    public Annonce publier(Map<String, Object> champs) {
        JsonNode collection = lire(URI.create(lien(lire(racine), "annonces")));
        JsonNode modele = collection.path("_templates").path("default");
        if (modele.isMissingNode()) {
            throw new ErreurApi(0, "Le serveur ne propose pas la création d'annonce : connectez-vous d'abord");
        }
        verifier(modele.path("properties"), champs);
        String corps;
        try {
            corps = json.writeValueAsString(champs);
        } catch (IOException e) {
            throw new ErreurApi("Annonce illisible", e);
        }
        HttpRequest requete = requete(URI.create(modele.path("target").asText()))
                .header("Content-Type", modele.path("contentType").asText("application/json"))
                .POST(HttpRequest.BodyPublishers.ofString(corps)).build();
        return annonce(lire(requete));
    }

    /** Champs obligatoires présents et valeurs dans les options du modèle ; toutes les anomalies sont signalées. */
    private static void verifier(JsonNode proprietes, Map<String, Object> champs) {
        List<String> manquants = new ArrayList<>();
        List<String> invalides = new ArrayList<>();
        for (JsonNode propriete : proprietes) {
            String nom = propriete.path("name").asText();
            Object valeur = champs.get(nom);
            boolean vide = valeur == null || valeur.toString().isBlank();
            if (vide && propriete.path("required").asBoolean()) {
                manquants.add(nom);
            }
            JsonNode options = propriete.path("options").path("inline");
            if (!vide && options.isArray() && !options.isEmpty()) {
                List<String> permises = new ArrayList<>();
                options.forEach(option -> permises.add(option.asText()));
                if (!permises.contains(valeur.toString())) {
                    invalides.add("« " + nom + " » = " + valeur + " (valeurs permises : "
                            + String.join(", ", permises) + ")");
                }
            }
        }
        List<String> problemes = new ArrayList<>();
        if (!manquants.isEmpty()) {
            problemes.add("champs obligatoires manquants : " + String.join(", ", manquants));
        }
        if (!invalides.isEmpty()) {
            problemes.add("valeurs invalides : " + String.join(" ; ", invalides));
        }
        if (!problemes.isEmpty()) {
            throw new ErreurApi(0, "Annonce incomplète – " + String.join(" – ", problemes));
        }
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
        return lire(requete(uri).GET().build());
    }

    /** Début de requête : représentation acceptée et, si on est connecté, jeton en {@code Bearer}. */
    private HttpRequest.Builder requete(URI uri) {
        HttpRequest.Builder requete = HttpRequest.newBuilder(uri).header("Accept", ACCEPT);
        if (jeton != null) {
            requete.header("Authorization", "Bearer " + jeton.valeur());
        }
        return requete;
    }

    private JsonNode lire(HttpRequest requete) {
        HttpResponse<String> reponse = envoyer(requete);
        if (reponse.statusCode() / 100 != 2) {
            throw erreur(reponse);
        }
        try {
            return json.readTree(reponse.body());
        } catch (IOException e) {
            throw new ErreurApi("Réponse illisible de " + requete.uri(), e);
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
